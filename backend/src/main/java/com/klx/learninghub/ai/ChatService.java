package com.klx.learninghub.ai;

import com.klx.learninghub.ai.ToolGateway.ToolResult;
import com.klx.learninghub.common.*;
import com.klx.learninghub.security.Caller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.*;

/**
 * Supervisor + authorized agents. A deterministic planner selects at most 4 allow-listed read tools for the caller's role;
 * their facts are the only evidence. An OpenAI model may phrase the answer, but a validator rejects any answer whose
 * numbers are not present in the evidence, and an unavailable model degrades to the deterministic answer (never to guessing).
 */
@Service
public class ChatService {
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    static final int MAX_STEPS = 4, MAX_INPUT = 2000;
    private static final Pattern NUM = Pattern.compile("\\d+(?:[.,]\\d+)?");

    private final JdbcTemplate jdbc; private final ToolGateway tools; private final ObjectProvider<ChatModel> model; private final Props props; private final AuditService audit;
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final ExecutorService modelPool = Executors.newCachedThreadPool();
    @org.springframework.beans.factory.annotation.Value("${spring.ai.openai.api-key:}") private String openAiKey;
    private final Set<String> cancelled = ConcurrentHashMap.newKeySet();
    private final Map<String, Deque<Long>> rate = new ConcurrentHashMap<>();
    private final AtomicInteger modelFailures = new AtomicInteger(); private volatile long breakerUntil;

    public ChatService(JdbcTemplate jdbc, ToolGateway tools, ObjectProvider<ChatModel> model, Props props, AuditService audit) {
        this.jdbc = jdbc; this.tools = tools; this.model = model; this.props = props; this.audit = audit;
    }

    public record ChatRequest(String conversationId, String message, String clientRequestId) {}

    public Map<String, Object> submit(Caller c, ChatRequest r) {
        if (r == null || r.message() == null || r.message().isBlank()) throw ApiException.invalid("EMPTY_MESSAGE", "message is required");
        if (r.message().length() > MAX_INPUT) throw ApiException.invalid("INPUT_TOO_LONG", "message exceeds " + MAX_INPUT + " characters");
        checkRate(c);
        UUID conv;
        if (r.conversationId() != null) {
            conv = parse(r.conversationId());
            Integer own = jdbc.queryForObject("select count(*) from chat_conversation where id = ? and owner_employee_id = ? and owner_role = ? and not deleted", Integer.class, conv, c.employeeId(), c.role());
            if (own == null || own == 0) throw ApiException.notFound();     // cross-user and cross-role conversations are not visible
        } else {
            conv = UUID.randomUUID();
            jdbc.update("insert into chat_conversation(id, owner_employee_id, owner_role, title) values (?,?,?,?)", conv, c.employeeId(), c.role(), r.message().strip().substring(0, Math.min(60, r.message().strip().length())));
        }
        Integer seq = jdbc.queryForObject("select coalesce(max(seq),0) from chat_message where conversation_id = ?", Integer.class, conv);
        jdbc.update("insert into chat_message(conversation_id, seq, role, content, status) values (?,?,'user',?,'COMPLETE')", conv, seq + 1, r.message().strip());
        UUID exec = UUID.randomUUID();
        jdbc.update("insert into chat_message(id, conversation_id, seq, role, content, status) values (?,?,?, 'assistant', null, 'PENDING')", exec, conv, seq + 2);
        audit.record(c, "CHAT_ACCEPTED", "conversation", conv.toString(), null, Map.of("length", r.message().length()));      // raw prompt is not logged
        String question = r.message().strip();
        pool.submit(() -> run(c, exec, question));
        return Map.of("conversationId", conv, "executionId", exec, "status", "PENDING");
    }

    /** At most 20 questions per minute per person and role (shared by the legacy and the streaming endpoints). */
    void checkRate(Caller c) {
        Deque<Long> q = rate.computeIfAbsent(c.id() + c.role(), k -> new ArrayDeque<>());
        synchronized (q) { long now = System.currentTimeMillis(); while (!q.isEmpty() && now - q.peekFirst() > 60_000) q.pollFirst(); if (q.size() >= 20) throw new ApiException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many questions; wait a minute"); q.addLast(now); }
    }

    private UUID parse(String s) { try { return UUID.fromString(s); } catch (Exception e) { throw ApiException.notFound(); } }

    void run(Caller c, UUID exec, String question) {
        Map<String, Object> meta = new LinkedHashMap<>(); String answer; String status = "COMPLETE";
        try {
            Intent.Result intent = Intent.classify(c.role(), question);
            if (intent.kind() != Intent.Kind.PLAN) {
                // Off-topic or out-of-scope: refuse without calling any tool or the model, so nothing outside the caller's scope can leak.
                audit.record(c, "AI_REFUSED", "chat", exec.toString(), intent.kind().name(), null, null, null);
                meta.put("steps", List.of()); meta.put("evidence", List.of()); meta.put("mode", "DETERMINISTIC"); meta.put("aiModelAvailable", false);
                meta.put("refused", intent.kind().name()); meta.put("period", "not applicable");
                jdbc.update("update chat_message set content = ?, citations = ?::jsonb, status = ? where id = ? and status = 'PENDING'", Intent.refusal(c.role(), intent.kind()), Json.write(meta), "COMPLETE", exec);
                return;
            }
            List<String[]> plan = intent.plan();
            List<Map<String, Object>> steps = new ArrayList<>(); List<String> evidence = new ArrayList<>(); List<String> sentences = new ArrayList<>(); Map<String, Object> facts = new LinkedHashMap<>();
            LocalDateHolder ref = new LocalDateHolder();
            for (String[] p : plan.stream().limit(MAX_STEPS).toList()) {
                if (cancelled.contains(exec.toString())) break;
                Map<String, Object> args = new LinkedHashMap<>(); if (p[1] != null) args.put("query", p[1]); args.put("limit", 5);   // tools report the true total and name the first five, then "and N more"
                try {
                    ToolResult t = tools.call(c, p[0], args);
                    steps.add(Map.of("tool", p[0], "availability", t.availability())); evidence.addAll(t.evidenceIds()); sentences.add(t.summary()); facts.put(p[0], t.data()); ref.value = String.valueOf(t.referenceDate());
                } catch (ApiException e) { steps.add(Map.of("tool", p[0], "availability", "UNAVAILABLE", "error", e.code)); }
            }
            if (cancelled.remove(exec.toString())) { jdbc.update("update chat_message set status = 'CANCELLED' where id = ? and status = 'PENDING'", exec); return; }
            answer = sentences.isEmpty() ? "I could not find authorized data to answer that question." : String.join(" ", sentences);
            String mode = "DETERMINISTIC";
            String phrased = phrase(question, Json.write(facts), answer).text();
            if (phrased != null) { answer = phrased; mode = "MODEL"; }
            meta.put("steps", steps); meta.put("evidence", new LinkedHashSet<>(evidence)); meta.put("mode", mode); meta.put("aiModelAvailable", mode.equals("MODEL"));
            meta.put("referenceDate", ref.value); meta.put("period", "as of reference date");
        } catch (Exception e) {
            log.warn("Chat execution failed", e); status = "FAILED"; answer = "The assistant could not complete this request."; meta.put("error", "AI_UNAVAILABLE");
        }
        if (cancelled.remove(exec.toString())) { jdbc.update("update chat_message set status = 'CANCELLED' where id = ?", exec); return; }
        jdbc.update("update chat_message set content = ?, citations = ?::jsonb, status = ? where id = ? and status = 'PENDING'", answer, Json.write(meta), status, exec);
    }

    static final class LocalDateHolder { String value; }

    /** Supervisor intent classification -> allow-listed tool names per role (bounded to MAX_STEPS). */
    List<String[]> plan(Caller c, String q) { return Intent.classify(c.role(), q).plan(); }

    /** The model's wording ({@code text} is null when it is not used) and what the call really consumed. */
    record Phrasing(String text, long inputTokens, long outputTokens, boolean unknown) {
        static final Phrasing NOT_CALLED = new Phrasing(null, 0, 0, false);
    }

    /** Optional model phrasing, grounded on the facts and validated. A null text keeps the deterministic answer. */
    Phrasing phrase(String question, String facts, String deterministic) {
        if (!props.aiEnabled || System.currentTimeMillis() < breakerUntil) return Phrasing.NOT_CALLED;
        ChatModel cm = model.getIfAvailable();
        if (cm == null || !modelConfigured()) return Phrasing.NOT_CALLED;
        Future<ChatResponse> f = modelPool.submit(() -> ChatClient.create(cm).prompt()
                .system("You are a learning assistant. Answer concisely using ONLY the FACTS provided. Never invent numbers, names or dates. If the facts do not answer the question, say so.")
                .user("QUESTION: " + question + "\nFACTS: " + facts + "\nDRAFT: " + deterministic).call().chatResponse());
        try {
            ChatResponse response = f.get(props.aiTimeout, TimeUnit.SECONDS);
            modelFailures.set(0);
            // Read the usage before judging the text: a rejected answer was still paid for.
            var usage = response == null || response.getMetadata() == null ? null : response.getMetadata().getUsage();
            long in = usage == null || usage.getPromptTokens() == null ? 0 : usage.getPromptTokens();
            long out = usage == null || usage.getCompletionTokens() == null ? 0 : usage.getCompletionTokens();
            String text = response == null || response.getResult() == null || response.getResult().getOutput() == null ? null : response.getResult().getOutput().getText();
            if (text != null && (text.isBlank() || !grounded(text, facts + " " + question + " " + deterministic))) {
                if (!text.isBlank()) log.info("model answer rejected: it contains a number not in the evidence");
                text = null;
            }
            return new Phrasing(text == null ? null : text.strip(), in, out, in == 0 && out == 0);
        } catch (Exception e) {
            f.cancel(true);
            log.warn("model call failed, keeping the deterministic answer: {}", e.toString());
            if (modelFailures.incrementAndGet() >= 3) { breakerUntil = System.currentTimeMillis() + 30_000; modelFailures.set(0); }
            return new Phrasing(null, 0, 0, true);
        }
    }

    /** Without an API key the model is never called, so the assistant stays deterministic instead of failing each request. */
    private boolean modelConfigured() {
        return openAiKey != null && !openAiKey.isBlank() && !openAiKey.equals(UNSET_KEY);
    }
    static final String UNSET_KEY = "unset";

    static boolean grounded(String answer, String evidenceText) {
        Matcher m = NUM.matcher(answer);
        while (m.find()) if (!evidenceText.contains(m.group().replace(',', '.'))) return false;
        return true;
    }

    // ---------------------------------------------------------------- reads
    public Map<String, Object> execution(Caller c, String id) {
        var rows = jdbc.queryForList("""
            select m.id, m.conversation_id, m.status, m.content, m.citations::text as meta from chat_message m join chat_conversation v on v.id = m.conversation_id
            where m.id = ? and m.role = 'assistant' and v.owner_employee_id = ? and v.owner_role = ? and not v.deleted""", parse(id), c.employeeId(), c.role());
        if (rows.isEmpty()) throw ApiException.notFound();
        var r = rows.get(0);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", r.get("id")); out.put("conversationId", r.get("conversation_id")); out.put("status", r.get("status")); out.put("answer", r.get("content"));
        if (r.get("meta") != null) out.putAll(Json.read((String) r.get("meta"), LinkedHashMap.class));
        return out;
    }

    public Map<String, Object> cancel(Caller c, String id) {
        var e = execution(c, id);
        if ("PENDING".equals(e.get("status"))) { cancelled.add(id); jdbc.update("update chat_message set status = 'CANCELLED' where id = ? and status = 'PENDING'", parse(id)); }
        return execution(c, id);
    }

    public Map<String, Object> retry(Caller c, String id) {
        var e = execution(c, id);
        if (!List.of("FAILED", "CANCELLED").contains(String.valueOf(e.get("status")))) throw ApiException.conflict("NOT_RETRYABLE", "Only failed or cancelled executions can be retried");
        String q = jdbc.queryForObject("select content from chat_message where conversation_id = ? and role = 'user' and seq = (select seq - 1 from chat_message where id = ?)", String.class, parse(String.valueOf(e.get("conversationId"))), parse(id));
        cancelled.remove(id);
        jdbc.update("update chat_message set status = 'PENDING', content = null, citations = null where id = ?", parse(id));
        pool.submit(() -> run(c, parse(id), q));
        return execution(c, id);
    }

    public List<Map<String, Object>> conversations(Caller c) {
        return new ArrayList<>(jdbc.queryForList("select id, title, created_at as \"createdAt\" from chat_conversation where owner_employee_id = ? and owner_role = ? and not deleted order by created_at desc", c.employeeId(), c.role()));
    }

    public List<Map<String, Object>> messages(Caller c, String conv) {
        Integer own = jdbc.queryForObject("select count(*) from chat_conversation where id = ? and owner_employee_id = ? and owner_role = ? and not deleted", Integer.class, parse(conv), c.employeeId(), c.role());
        if (own == null || own == 0) throw ApiException.notFound();
        return new ArrayList<>(jdbc.queryForList("select id, seq, role, content, status, citations::text as meta, created_at as \"createdAt\" from chat_message where conversation_id = ? order by seq", parse(conv)));
    }

    public void delete(Caller c, String conv) {
        int n = jdbc.update("update chat_conversation set deleted = true where id = ? and owner_employee_id = ? and owner_role = ?", parse(conv), c.employeeId(), c.role());
        if (n == 0) throw ApiException.notFound();
    }
}
