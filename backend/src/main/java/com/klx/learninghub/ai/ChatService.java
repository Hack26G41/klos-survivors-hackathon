package com.klx.learninghub.ai;

import com.klx.learninghub.ai.ToolGateway.ToolResult;
import com.klx.learninghub.common.*;
import com.klx.learninghub.security.Caller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.*;

/**
 * Supervisor + authorized agents. A deterministic planner selects at most 4 allow-listed read tools for the caller's role;
 * their facts are the only evidence. A local Ollama model may phrase the answer, but a validator rejects any answer whose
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
    @org.springframework.beans.factory.annotation.Value("${spring.ai.ollama.base-url}") private String ollamaUrl;
    private volatile long reachableCheckedAt; private volatile boolean reachable;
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
        Deque<Long> q = rate.computeIfAbsent(c.id() + c.role(), k -> new ArrayDeque<>());
        synchronized (q) { long now = System.currentTimeMillis(); while (!q.isEmpty() && now - q.peekFirst() > 60_000) q.pollFirst(); if (q.size() >= 20) throw new ApiException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many questions; wait a minute"); q.addLast(now); }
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

    private UUID parse(String s) { try { return UUID.fromString(s); } catch (Exception e) { throw ApiException.notFound(); } }

    void run(Caller c, UUID exec, String question) {
        Map<String, Object> meta = new LinkedHashMap<>(); String answer; String status = "COMPLETE";
        try {
            List<String[]> plan = plan(c, question);
            List<Map<String, Object>> steps = new ArrayList<>(); List<String> evidence = new ArrayList<>(); List<String> sentences = new ArrayList<>(); Map<String, Object> facts = new LinkedHashMap<>();
            LocalDateHolder ref = new LocalDateHolder();
            for (String[] p : plan.stream().limit(MAX_STEPS).toList()) {
                if (cancelled.contains(exec.toString())) break;
                Map<String, Object> args = new LinkedHashMap<>(); if (p[1] != null) args.put("query", p[1]); args.put("limit", 5);
                try {
                    ToolResult t = tools.call(c, p[0], args);
                    steps.add(Map.of("tool", p[0], "availability", t.availability())); evidence.addAll(t.evidenceIds()); sentences.add(t.summary()); facts.put(p[0], t.data()); ref.value = String.valueOf(t.referenceDate());
                } catch (ApiException e) { steps.add(Map.of("tool", p[0], "availability", "UNAVAILABLE", "error", e.code)); }
            }
            if (cancelled.remove(exec.toString())) { jdbc.update("update chat_message set status = 'CANCELLED' where id = ? and status = 'PENDING'", exec); return; }
            answer = sentences.isEmpty() ? "I could not find authorized data to answer that question." : String.join(" ", sentences);
            String mode = "DETERMINISTIC";
            String phrased = phrase(question, Json.write(facts), answer);
            if (phrased != null) { answer = phrased; mode = "MODEL"; }
            boolean otherPerson = c.role().equals("EMPLOYEE") && question.contains("@");
            if (!c.is("TRAINING") && Pattern.compile("(all employees|everyone|whole company|company-wide)", Pattern.CASE_INSENSITIVE).matcher(question).find() || otherPerson)
                answer += " (I can only answer from data your " + c.role().toLowerCase() + " role is authorized to see.)";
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
    List<String[]> plan(Caller c, String q) {
        String m = q.toLowerCase(); List<String[]> p = new ArrayList<>();
        boolean cat = m.matches(".*\\b(course|courses|catalog|catalogue|search|find|learn about)\\b.*");
        String query = cat ? m.replaceAll(".*\\b(?:about|on|for|search|find)\\b\\s*", "").replaceAll("[?.!]", "").strip() : null;
        switch (c.role()) {
            case "EMPLOYEE" -> {
                if (m.contains("deadline") || m.contains("due") || m.contains("next")) p.add(new String[]{"get_my_next_deadline", null});
                if (m.contains("pending") || m.contains("mandatory") || m.contains("todo") || m.contains("to do") || m.contains("overdue") || m.contains("incomplete")) p.add(new String[]{"get_my_pending_training", null});
                if (m.contains("complian") || m.contains("status") || m.contains("risk")) p.add(new String[]{"get_my_compliance", null});
                if (m.contains("recommend")) p.add(new String[]{"get_my_recommendations", null});
                if (m.contains("certif")) p.add(new String[]{"get_my_certifications", null});
                if (m.contains("path")) p.add(new String[]{"get_my_learning_path_progress", null});
                if (cat) p.add(new String[]{"search_training_catalogue", query});
                if (p.isEmpty()) { p.add(new String[]{"get_my_learning_profile", null}); p.add(new String[]{"get_my_next_deadline", null}); }
            }
            case "MANAGER" -> {
                if (m.contains("risk")) p.add(new String[]{"get_team_at_risk_employees", null});
                if (m.contains("non-compliant") || m.contains("non compliant") || m.contains("overdue")) p.add(new String[]{"get_team_non_compliant_employees", null});
                if (m.contains("deadline") || m.contains("due")) p.add(new String[]{"get_team_upcoming_deadlines", null});
                if (m.contains("kpi") || m.contains("hours") || m.contains("request") || m.contains("implementation")) p.add(new String[]{"get_training_kpis", null});
                if (cat) p.add(new String[]{"search_training_catalogue", query});
                if (p.isEmpty() || m.contains("complian") || m.contains("team")) p.add(0, new String[]{"get_team_compliance", null});
            }
            default -> {
                if (m.contains("business unit") || m.matches(".*\\bbu\\b.*")) p.add(new String[]{"get_compliance_by_business_unit", null});
                if (m.contains("overdue")) p.add(new String[]{"get_overdue_obligations", null});
                if (m.contains("ifcam") || m.contains("directory") || m.contains("change report")) p.add(new String[]{"get_ifcam_change_summary", null});
                if (m.contains("import") || m.contains("diagnos") || m.contains("exception")) p.add(new String[]{"get_import_diagnostics", null});
                if (m.contains("audit")) p.add(new String[]{"get_authorized_audit_events", null});
                if (m.contains("config") || m.contains("reference date") || m.contains("window")) p.add(new String[]{"get_business_configuration", null});
                if (m.contains("kpi") || m.contains("hours") || m.contains("request") || m.contains("implementation")) p.add(new String[]{"get_training_kpis", null});
                if (cat) p.add(new String[]{"search_training_catalogue", query});
                if (p.isEmpty() || m.contains("complian") || m.contains("company")) p.add(0, new String[]{"get_company_compliance", null});
            }
        }
        return p;
    }

    /** Optional model phrasing, grounded on the facts and validated. Returns null to keep the deterministic answer. */
    String phrase(String question, String facts, String deterministic) {
        if (!props.aiEnabled || System.currentTimeMillis() < breakerUntil) return null;
        ChatModel cm = model.getIfAvailable();
        if (cm == null || !ollamaReachable()) return null;
        Future<String> f = modelPool.submit(() -> ChatClient.create(cm).prompt()
                .system("You are a learning assistant. Answer concisely using ONLY the FACTS provided. Never invent numbers, names or dates. If the facts do not answer the question, say so.")
                .user("QUESTION: " + question + "\nFACTS: " + facts + "\nDRAFT: " + deterministic).call().content());
        try {
            String out = f.get(props.aiTimeout, TimeUnit.SECONDS);
            modelFailures.set(0);
            if (out == null || out.isBlank() || !grounded(out, facts + " " + question + " " + deterministic)) return null;
            return out.strip();
        } catch (Exception e) {
            f.cancel(true);
            if (modelFailures.incrementAndGet() >= 3) { breakerUntil = System.currentTimeMillis() + 30_000; modelFailures.set(0); }
            return null;
        }
    }

    /** Cheap TCP probe (cached 15 s) so an absent local model degrades immediately instead of waiting for client retries. */
    private boolean ollamaReachable() {
        long now = System.currentTimeMillis();
        if (now - reachableCheckedAt < 15_000) return reachable;
        try {
            java.net.URI u = java.net.URI.create(ollamaUrl);
            try (java.net.Socket sock = new java.net.Socket()) { sock.connect(new java.net.InetSocketAddress(u.getHost(), u.getPort() > 0 ? u.getPort() : 11434), 500); reachable = true; }
        } catch (Exception e) { reachable = false; }
        reachableCheckedAt = now;
        return reachable;
    }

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
