package com.klx.learninghub.ai;

import com.klx.learninghub.ai.ToolGateway.ToolResult;
import com.klx.learninghub.api.ReminderController;
import com.klx.learninghub.api.WorkflowController;
import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;

/**
 * Phase 4 assistant: per-user conversation history, a server-sent-event stream whose phases and tool steps are real events,
 * rich answer blocks built from the same tool results as the screens, and actions that never write without explicit confirmation.
 * Only the deterministic, role-scoped tools in ToolGateway feed an answer; nothing here widens the scope.
 */
@Service
public class AssistantService {
    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);
    public static final String RETENTION_KEY = "assistant_retention_days";
    static final int MAX_INPUT = 2000, MAX_MESSAGES = 200, MAX_CONVERSATIONS = 100, UNDO_SECONDS = 45, PURGE_SECONDS = 60;
    static final String NEW_TITLE = "New conversation";

    private final JdbcTemplate jdbc; private final ToolGateway tools; private final ChatService chat; private final AuditService audit; private final ScopeService scope;
    private final DataService data; private final SettingsService settings; private final WorkflowController workflow; private final ReminderController reminders; private final Actions flows; private final com.klx.learninghub.api.LearningController learning;
    private final ExecutorService pool = new ThreadPoolExecutor(4, 4, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(16));
    private static final int MAX_STREAMS_PER_USER = 2;
    private static final java.util.regex.Pattern WRITE_CLAIM = java.util.regex.Pattern.compile("\\b(i (have |'ve )?(sent|submitted|requested|approved|reminded|created|enrolled)|has been (sent|submitted|approved|created)|have been (sent|submitted|reminded))\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    private final Map<String, java.util.concurrent.atomic.AtomicInteger> active = new ConcurrentHashMap<>();
    @jakarta.annotation.PreDestroy void shutdown() { pool.shutdownNow(); }
    private final Set<String> stopped = ConcurrentHashMap.newKeySet();

    private final Props props;
    public AssistantService(JdbcTemplate jdbc, ToolGateway tools, ChatService chat, AuditService audit, ScopeService scope, DataService data, SettingsService settings, WorkflowController workflow, ReminderController reminders, Actions flows, Props props, com.klx.learninghub.api.LearningController learning) {
        this.learning = learning;
        this.props = props;
        this.jdbc = jdbc; this.tools = tools; this.chat = chat; this.audit = audit; this.scope = scope; this.data = data; this.settings = settings; this.workflow = workflow; this.reminders = reminders; this.flows = flows;
    }

    public record StreamBody(String message, String mentionEmployeeId, Boolean regenerate, Boolean editLast, String clientRequestId) {}
    public record PatchBody(String title, Boolean pinned) {}
    public record FeedbackBody(String rating, String reason) {}
    public record ConfirmBody(String justification, String courseId, String decision, List<String> requestIds) {}

    // ------------------------------------------------------------------ capabilities and settings
    public Map<String, Object> capabilities(Caller c) {
        Map<String, Object> m = AssistantBlocks.capabilities(c.role());
        Map<String, List<String>> starters = new LinkedHashMap<>();
        AssistantBlocks.starters(c.role()).forEach((group, questions) -> {
            List<String> useful = questions.stream().filter(q -> answerable(c, q)).toList();
            if (!useful.isEmpty()) starters.put(group, useful);
        });
        m.put("starters", starters);
        m.put("asOf", String.valueOf(data.get().config.referenceDate())); m.put("maxInput", MAX_INPUT); m.put("retentionDays", retentionDays());
        m.put("maxMessages", MAX_MESSAGES); m.put("undoSeconds", UNDO_SECONDS);
        return m;
    }

    /** A question is only suggested when the app understands it and has something to show for it. */
    boolean answerable(Caller c, String question) {
        Understand.Parsed parsed = Understand.parse(c.role(), question, Understand.Memory.EMPTY, data.get().config.referenceDate(), buNames());
        Intent.Result intent = Intent.classify(c.role(), question);
        List<String[]> plan = parsed != null ? parsed.plan() : intent.kind() == Intent.Kind.PLAN ? intent.plan() : null;
        if (plan == null) return false;
        return plan.isEmpty() || plan.stream().anyMatch(p -> {
            Map<String, Object> args = new LinkedHashMap<>(); args.put("limit", 5); if (p[1] != null && !p[1].isBlank()) args.put("query", p[1]);
            if (parsed != null) toolArgs(parsed, args);
            return tools.hasData(c, p[0], args);
        });
    }

    /** What deserves attention today for this role, read with the same tools and permissions as the screens. */
    public Map<String, Object> briefing(Caller c, String lang) {
        String l = "fr".equals(lang) ? "fr" : lang != null && lang.startsWith("pt") ? "pt" : "en";
        List<String> names = switch (c.role()) {
            case "MANAGER" -> List.of("get_team_compliance", "get_pending_approvals");
            case "TRAINING" -> List.of("get_company_compliance", "get_pending_approvals");
            case "FINANCE" -> List.of("get_pending_approvals", "get_budget_status");
            default -> List.of("get_my_pending_training", "get_my_next_deadline", "get_my_requests");
        };
        List<String> lines = new ArrayList<>();
        for (String name : names) {
            try { lines.add(tools.call(c, name, new LinkedHashMap<>(Map.of("limit", 5, "lang", l))).summary()); }
            catch (ApiException e) { log.debug("briefing skipped {}: {}", name, e.code); }
        }
        AssistantBlocks.Built b = AssistantBlocks.Built.empty(); padFollowUps(c, b);
        Map<String, Object> out = new LinkedHashMap<>(); out.put("role", c.role()); out.put("lines", lines); out.put("followUps", b.followUps()); out.put("asOf", String.valueOf(data.get().config.referenceDate()));
        return out;
    }

    public int retentionDays() { int d = settings.getInt(RETENTION_KEY, 90); return d < 1 ? 90 : Math.min(d, 3650); }

    public int setRetention(Caller c, Integer days) {
        if (days == null || days < 7 || days > 3650) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "days must be between 7 and 3650", Map.of("days", "range"));
        int before = retentionDays(); settings.put(RETENTION_KEY, String.valueOf(days), c.id());
        audit.record(c, "ASSISTANT_RETENTION_CHANGED", "assistant", "retention", Map.of("days", before), Map.of("days", days));
        return days;
    }

    // ------------------------------------------------------------------ history
    private Map<String, Object> own(Caller c, UUID id, boolean allowDeleted) {
        var rows = jdbc.queryForList("select id, title, pinned, created_at, updated_at, deleted, deleted_at, owner_role, owner_employee_id from chat_conversation where id = ?", id);
        if (rows.isEmpty()) throw ApiException.notFound();
        var r = rows.get(0);
        boolean mine = c.employeeId().equals(r.get("owner_employee_id")) && c.role().equals(r.get("owner_role"));
        if (!mine) { audit.deny(c, "ASSISTANT_ACCESS_DENIED", "conversation", id.toString()); throw ApiException.notFound(); }   // another person's or another role's history is never revealed
        if (Boolean.TRUE.equals(r.get("deleted")) && !allowDeleted) throw ApiException.notFound();
        return r;
    }

    private static UUID parse(String s) { try { return UUID.fromString(s); } catch (Exception e) { throw ApiException.notFound(); } }

    private static Map<String, Object> conv(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.get("id")); m.put("title", r.get("title")); m.put("pinned", r.get("pinned")); m.put("role", r.get("owner_role"));
        m.put("createdAt", String.valueOf(r.get("created_at"))); m.put("updatedAt", String.valueOf(r.get("updated_at")));
        return m;
    }

    public List<Map<String, Object>> list(Caller c, String q) {
        purgeDeleted();
        String like = q == null || q.isBlank() ? null : "%" + q.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var rows = like == null
                ? jdbc.queryForList("select * from chat_conversation where owner_employee_id = ? and owner_role = ? and not deleted order by pinned desc, updated_at desc limit 200", c.employeeId(), c.role())
                : jdbc.queryForList("""
                    select * from chat_conversation v where owner_employee_id = ? and owner_role = ? and not deleted
                      and (title ilike ? escape '\\' or exists (select 1 from chat_message m where m.conversation_id = v.id and m.content ilike ? escape '\\'))
                    order by pinned desc, updated_at desc limit 200""", c.employeeId(), c.role(), like, like);
        List<Map<String, Object>> out = new ArrayList<>(); for (var r : rows) out.add(conv(r));
        return out;
    }

    public Map<String, Object> create(Caller c) {
        Integer n = jdbc.queryForObject("select count(*) from chat_conversation where owner_employee_id = ? and owner_role = ? and not deleted", Integer.class, c.employeeId(), c.role());
        if (n != null && n >= MAX_CONVERSATIONS) {   // history cap: the oldest unpinned conversation makes room
            var old = jdbc.queryForList("select id from chat_conversation where owner_employee_id = ? and owner_role = ? and not deleted and not pinned order by updated_at limit ?", UUID.class, c.employeeId(), c.role(), n - MAX_CONVERSATIONS + 1);
            if (old.size() < n - MAX_CONVERSATIONS + 1) throw ApiException.conflict("HISTORY_FULL", "Unpin or delete a conversation first");
            for (UUID id : old) { hardDelete(id); audit.record(c, "ASSISTANT_CONVERSATION_DELETED", "conversation", id.toString(), null, Map.of("reason", "history cap")); }
        }
        UUID id = UUID.randomUUID();
        jdbc.update("insert into chat_conversation(id, owner_employee_id, owner_role, title) values (?,?,?,?)", id, c.employeeId(), c.role(), NEW_TITLE);
        audit.record(c, "ASSISTANT_CONVERSATION_CREATED", "conversation", id.toString(), null, null);
        return conv(own(c, id, false));
    }

    public Map<String, Object> get(Caller c, String idStr) {
        UUID id = parse(idStr); var r = own(c, id, false);
        jdbc.update("update chat_message set status = 'FAILED', content = 'The assistant could not complete this request.' where conversation_id = ? and status = 'PENDING' and created_at < now() - interval '5 minutes'", id);
        resolveStale(c, id);
        List<Map<String, Object>> msgs = new ArrayList<>();
        var actions = jdbc.queryForList("select id, message_id, kind, title, status, result::text as result from assistant_action where conversation_id = ? order by created_at", id);
        for (var m : jdbc.queryForList("select id, seq, role, content, status, citations::text as meta, blocks::text as blocks, feedback_rating, feedback_reason, created_at from chat_message where conversation_id = ? order by seq", id)) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", m.get("id")); o.put("seq", m.get("seq")); o.put("role", m.get("role")); o.put("content", m.get("content")); o.put("status", m.get("status")); o.put("createdAt", String.valueOf(m.get("created_at")));
            if (m.get("meta") != null) o.put("meta", Json.read((String) m.get("meta"), LinkedHashMap.class));
            if (m.get("blocks") != null) o.putAll(Json.read((String) m.get("blocks"), LinkedHashMap.class));
            if (m.get("feedback_rating") != null) o.put("feedback", Map.of("rating", m.get("feedback_rating"), "reason", String.valueOf(m.get("feedback_reason") == null ? "" : m.get("feedback_reason"))));
            List<Map<String, Object>> acts = new ArrayList<>();
            for (var a : actions) if (Objects.equals(a.get("message_id"), m.get("id"))) acts.add(actionView(a));
            if (!acts.isEmpty()) o.put("actions", acts);
            msgs.add(o);
        }
        Map<String, Object> out = conv(r); out.put("messages", msgs);
        return out;
    }

    private static Map<String, Object> actionView(Map<String, Object> a) {
        Map<String, Object> m = new LinkedHashMap<>(); m.put("id", a.get("id")); m.put("kind", a.get("kind")); m.put("title", a.get("title")); m.put("status", a.get("status"));
        if (a.get("result") != null) m.put("result", Json.read((String) a.get("result"), LinkedHashMap.class));
        return m;
    }

    public Map<String, Object> patch(Caller c, String idStr, PatchBody b) {
        UUID id = parse(idStr); var r = own(c, id, false);
        if (b == null || (b.title() == null && b.pinned() == null)) throw ApiException.invalid("VALIDATION_FAILED", "title or pinned is required");
        if (b.title() != null) {
            String t = b.title().strip();
            if (t.isEmpty() || t.length() > 80) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "title must be 1 to 80 characters", Map.of("title", t.isEmpty() ? "required" : "max 80"));
            jdbc.update("update chat_conversation set title = ?, title_custom = true where id = ?", t, id);
            audit.record(c, "ASSISTANT_CONVERSATION_RENAMED", "conversation", id.toString(), Map.of("title", String.valueOf(r.get("title"))), Map.of("title", t));
        }
        if (b.pinned() != null) jdbc.update("update chat_conversation set pinned = ? where id = ?", b.pinned(), id);
        return conv(own(c, id, false));
    }

    /** Soft delete so the undo toast can restore it; content is purged shortly after (see purgeDeleted). The audit event stays. */
    public void delete(Caller c, String idStr) {
        UUID id = parse(idStr); own(c, id, false);
        jdbc.update("update chat_conversation set deleted = true, deleted_at = now() where id = ?", id);
        audit.record(c, "ASSISTANT_CONVERSATION_DELETED", "conversation", id.toString(), null, null);
    }

    public Map<String, Object> restore(Caller c, String idStr) {
        UUID id = parse(idStr); var r = own(c, id, true);
        if (!Boolean.TRUE.equals(r.get("deleted"))) return conv(r);
        Integer ok = jdbc.queryForObject("select count(*) from chat_conversation where id = ? and deleted_at > now() - make_interval(secs => ?)", Integer.class, id, UNDO_SECONDS);
        if (ok == null || ok == 0) throw ApiException.conflict("UNDO_EXPIRED", "This conversation was already removed");
        jdbc.update("update chat_conversation set deleted = false, deleted_at = null where id = ?", id);
        audit.record(c, "ASSISTANT_CONVERSATION_RESTORED", "conversation", id.toString(), null, null);
        return conv(own(c, id, false));
    }

    public int clearAll(Caller c) {
        var ids = jdbc.queryForList("select id from chat_conversation where owner_employee_id = ? and owner_role = ?", UUID.class, c.employeeId(), c.role());
        for (UUID id : ids) hardDelete(id);
        audit.record(c, "ASSISTANT_HISTORY_CLEARED", "assistant", c.id(), null, Map.of("conversations", ids.size()));
        return ids.size();
    }

    void hardDelete(UUID id) {
        jdbc.update("delete from assistant_action where conversation_id = ?", id);
        jdbc.update("delete from chat_message where conversation_id = ?", id);
        jdbc.update("delete from chat_conversation where id = ?", id);
    }

    /** Removes the content of conversations deleted by the user once the undo window is over (the audit event is kept). */
    public int purgeDeleted() {
        var ids = jdbc.queryForList("select id from chat_conversation where deleted and (deleted_at is null or deleted_at < now() - make_interval(secs => ?))", UUID.class, PURGE_SECONDS);
        for (UUID id : ids) hardDelete(id);
        return ids.size();
    }

    /** Daily: deletes conversations not touched within the configured retention period. */
    public int applyRetention() {
        var ids = jdbc.queryForList("select id from chat_conversation where updated_at < now() - make_interval(days => ?)", UUID.class, retentionDays());
        for (UUID id : ids) hardDelete(id);
        if (!ids.isEmpty()) audit.record(null, "ASSISTANT_RETENTION_APPLIED", "assistant", "retention", "OK", null, Map.of("conversations", ids.size(), "days", retentionDays()), "scheduler");
        return ids.size();
    }

    public void feedback(Caller c, String messageId, FeedbackBody b) {
        if (b == null || b.rating() == null || !List.of("UP", "DOWN").contains(b.rating())) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "rating must be UP or DOWN", Map.of("rating", "UP or DOWN"));
        if (b.reason() != null && b.reason().length() > 500) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "reason is limited to 500 characters", Map.of("reason", "max 500"));
        int n = jdbc.update("update chat_message set feedback_rating = ?, feedback_reason = ? where id = ? and role = 'assistant' and conversation_id in (select id from chat_conversation where owner_employee_id = ? and owner_role = ? and not deleted)",
                b.rating(), b.reason() == null || b.reason().isBlank() ? null : b.reason().strip(), parse(messageId), c.employeeId(), c.role());
        if (n == 0) throw ApiException.notFound();
        audit.record(c, "ASSISTANT_FEEDBACK", "message", messageId, null, Map.of("rating", b.rating()));
    }

    public void stop(Caller c, String messageId) {
        var rows = jdbc.queryForList("select 1 from chat_message m join chat_conversation v on v.id = m.conversation_id where m.id = ? and m.status = 'PENDING' and v.owner_employee_id = ? and v.owner_role = ?", parse(messageId), c.employeeId(), c.role());
        if (rows.isEmpty()) throw ApiException.notFound();
        stopped.add(messageId);
    }

    // ------------------------------------------------------------------ streaming
    /** Lists shown as tables: the screen shows the first rows and unfolds the rest, so more than a sentence's worth is read. */
    private static final Set<String> TABLE_TOOLS = Set.of("get_team_non_compliant_employees", "get_team_at_risk_employees", "get_team_upcoming_deadlines", "get_pending_approvals",
            "get_overdue_obligations", "get_my_compliance", "get_my_pending_training", "get_my_requests");

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("get_my_learning_profile", "Looking up your learning profile"), Map.entry("get_my_pending_training", "Looking up your obligations"),
            Map.entry("get_my_next_deadline", "Looking up your next deadline"), Map.entry("get_my_recommendations", "Looking up your recommendations"),
            Map.entry("get_my_compliance", "Checking your compliance"), Map.entry("get_my_certifications", "Looking up your certifications"),
            Map.entry("get_my_learning_path_progress", "Looking up your learning paths"), Map.entry("get_team_compliance", "Summarising your team"),
            Map.entry("get_team_at_risk_employees", "Finding at-risk people in your team"), Map.entry("get_team_non_compliant_employees", "Finding non-compliant people in your team"),
            Map.entry("get_team_upcoming_deadlines", "Looking up your team's deadlines"), Map.entry("get_person_compliance", "Looking up this person"), Map.entry("get_status_reasons", "Checking why"),
            Map.entry("get_company_compliance", "Calculating company compliance"), Map.entry("get_compliance_by_business_unit", "Comparing business units"),
            Map.entry("get_overdue_obligations", "Looking up overdue obligations"), Map.entry("get_training_kpis", "Reading training indicators"),
            Map.entry("get_training_hours", "Reading training hours"), Map.entry("get_training_request_statistics", "Reading request statistics"),
            Map.entry("search_training_catalogue", "Searching the catalogue"), Map.entry("plan_career_path", "Planning your career path"), Map.entry("get_onboarding_status", "Checking newcomers"), Map.entry("get_workforce_summary", "Reading the skills map"), Map.entry("get_skill_gaps", "Looking for skills without a course"), Map.entry("get_ifcam_change_summary", "Reading the latest IFCAM run"),
            Map.entry("get_import_diagnostics", "Reading import diagnostics"), Map.entry("get_authorized_audit_events", "Reading the audit trail"),
            Map.entry("get_business_configuration", "Reading the configuration"));

    public static String toolLabel(String tool) { return LABELS.getOrDefault(tool, tool.replace('_', ' ')); }

    private static void emit(SseEmitter em, String name, Object payload) throws IOException {
        em.send(SseEmitter.event().name(name).data(Json.write(payload), org.springframework.http.MediaType.APPLICATION_JSON));
    }

    /** Validates synchronously (so errors are ordinary JSON problems), stores the question, then streams the answer on a worker thread. */
    public SseEmitter stream(Caller c, String convStr, StreamBody b) {
        UUID conv = parse(convStr); own(c, conv, false);
        boolean regenerate = b != null && Boolean.TRUE.equals(b.regenerate()), edit = b != null && Boolean.TRUE.equals(b.editLast());
        String question;
        List<Object> replaced = new ArrayList<>();   // usage of answers this one replaces: it was spent, so it stays in the totals
        List<Map<String, Object>> last = jdbc.queryForList("select id, seq, role, status from chat_message where conversation_id = ? order by seq desc limit 2", conv);
        if (!last.isEmpty() && "PENDING".equals(last.get(0).get("status"))) throw ApiException.conflict("BUSY", "An answer is already being written");
        if (regenerate) {
            if (last.size() < 2 || !"assistant".equals(last.get(0).get("role"))) throw ApiException.conflict("NOTHING_TO_REGENERATE", "There is no answer to regenerate");
            question = jdbc.queryForObject("select content from chat_message where id = ?", String.class, last.get(1).get("id"));
            replaced.addAll(spent(last.get(0).get("id")));
            jdbc.update("delete from chat_message where id = ?", last.get(0).get("id"));
        } else {
            if (b == null || b.message() == null || b.message().isBlank()) throw ApiException.invalid("EMPTY_MESSAGE", "message is required");
            if (b.message().length() > MAX_INPUT) throw ApiException.invalid("INPUT_TOO_LONG", "message exceeds " + MAX_INPUT + " characters");
            question = b.message().strip();
            if (edit) {   // edit-and-resend replaces the last question and its answer
                if (last.isEmpty()) throw ApiException.conflict("NOTHING_TO_EDIT", "There is no question to edit");
                int drop = "assistant".equals(last.get(0).get("role")) && last.size() > 1 && "user".equals(last.get(1).get("role")) ? 2 : 1;
                for (int i = 0; i < drop; i++) { replaced.addAll(spent(last.get(i).get("id"))); jdbc.update("delete from chat_message where id = ?", last.get(i).get("id")); }
            }
        }
        UUID mention = null;
        if (b != null && b.mentionEmployeeId() != null && !b.mentionEmployeeId().isBlank()) {
            if (c.is("EMPLOYEE")) throw ApiException.forbidden();
            mention = scope.parse(b.mentionEmployeeId());
            if (!scope.canSee(c, mention)) { audit.deny(c, "ASSISTANT_MENTION_DENIED", "employee", b.mentionEmployeeId()); throw ApiException.notFound(); }
        }
        chat.checkRate(c);
        String ukey = c.employeeId() + "/" + c.role();
        var counter = active.computeIfAbsent(ukey, k -> new java.util.concurrent.atomic.AtomicInteger());
        if (counter.incrementAndGet() > MAX_STREAMS_PER_USER) { counter.decrementAndGet(); throw new ApiException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_STREAMS", "Wait for your current answers to finish"); }
        boolean submitted = false;
        try {
        Integer count = jdbc.queryForObject("select count(*) from chat_message where conversation_id = ?", Integer.class, conv);
        if (count != null && count >= MAX_MESSAGES) throw ApiException.conflict("CONVERSATION_FULL", "This conversation is full; start a new one");
        Integer seq = jdbc.queryForObject("select coalesce(max(seq),0) from chat_message where conversation_id = ?", Integer.class, conv);
        UUID userMsg = UUID.randomUUID(), exec = UUID.randomUUID();
        if (!regenerate) jdbc.update("insert into chat_message(id, conversation_id, seq, role, content, status) values (?,?,?, 'user', ?, 'COMPLETE')", userMsg, conv, ++seq, question);
        jdbc.update("insert into chat_message(id, conversation_id, seq, role, content, status, citations) values (?,?,?, 'assistant', null, 'PENDING', ?::jsonb)", exec, conv, seq + 1, replaced.isEmpty() ? null : Json.write(Map.of("replacedUsage", replaced)));
        boolean first = jdbc.queryForObject("select count(*) from chat_message where conversation_id = ? and role = 'user'", Integer.class, conv) == 1;
        jdbc.update("update chat_conversation set updated_at = now()" + (first ? ", title = case when title_custom then title else ? end" : "") + " where id = ?", first ? new Object[]{title(question), conv} : new Object[]{conv});
        audit.record(c, "CHAT_ACCEPTED", "conversation", conv.toString(), null, Map.of("length", question.length(), "stream", true));   // the prompt itself is not logged
        SseEmitter em = new SseEmitter(120_000L);
        final UUID mentionId = mention; final String q = question;
        em.onTimeout(() -> stopped.add(exec.toString())); em.onError(e -> stopped.add(exec.toString()));
        try { pool.submit(() -> { try { run(c, em, conv, userMsg, exec, q, mentionId); } finally { counter.decrementAndGet(); } }); submitted = true; }
        catch (RejectedExecutionException e) { jdbc.update("update chat_message set status = 'FAILED', content = 'The assistant is busy. Try again in a moment.' where id = ?", exec); throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "ASSISTANT_BUSY", "The assistant is busy. Try again in a moment."); }
        return em;
        } catch (org.springframework.dao.DuplicateKeyException e) { throw ApiException.conflict("BUSY", "An answer is already being written");
        } finally { if (!submitted) counter.decrementAndGet(); }
    }

    static String title(String q) { String t = q.replaceAll("\\s+", " ").strip(); return t.length() <= 60 ? t : t.substring(0, 57).strip() + "…"; }

    private void run(Caller c, SseEmitter em, UUID conv, UUID userMsg, UUID exec, String question, UUID mention) {
        String id = exec.toString(); StringBuilder partial = new StringBuilder();
        Map<String, Object> meta = new LinkedHashMap<>();
        try {
            emit(em, "meta", Map.of("conversationId", conv, "userMessageId", userMsg, "assistantMessageId", exec, "executionId", exec));
            emit(em, "phase", Map.of("id", "UNDERSTAND", "label", "Understanding your question…"));
            String classify = mention == null ? question : question.replaceAll("@\\S+", " ").strip();
            Understand.Memory mem = memory(conv, exec);
            Named named = mention != null ? Named.NONE : personNamed(c, classify);
            if (mention == null && c.is("FINANCE") && asksAboutSomeone(c, classify)) named = new Named(null, true);
            if (named.inScope() != null && !c.is("EMPLOYEE") && !classify.toLowerCase(Locale.ROOT).matches(".*(assign|delegat|d[eé]l[eé]gu|atribu|affect|remind|relanc|lembr).*")) {
                mention = named.inScope(); question = classify;
            }
            Understand.Parsed parsed = mention != null ? null : Understand.parse(c.role(), classify, mem, data.get().config.referenceDate(), buNames());
            String lang = parsed != null ? parsed.lang() : Lang.detect(question);
            Intent.Result intent = mention != null && classify.isBlank() ? new Intent.Result(Intent.Kind.PLAN, List.of()) : Intent.classify(c.role(), classify);
            // "Everyone is responsible for our security" is a course, not a request about other people
            if (intent.kind() == Intent.Kind.OUT_OF_SCOPE && Intent.classify(c.role(), withoutCourseTitles(classify)).kind() != Intent.Kind.OUT_OF_SCOPE)
                intent = new Intent.Result(Intent.Kind.PLAN, Intent.classify(c.role(), withoutCourseTitles(classify)).plan());
            // another person's data is refused even when the rest of the sentence was understood
            boolean outsideUnit = (c.is("MANAGER") || c.is("EMPLOYEE")) && Understand.buIn(Lang.norm(classify), buNames(), classify) != null;   // business units are wider than these roles
            boolean outOfScope = named.outside() || outsideUnit || intent.kind() == Intent.Kind.OUT_OF_SCOPE && (parsed == null || !"SWITCH_ROLE".equals(parsed.intent()));
            boolean offTopic = !outOfScope && parsed == null && intent.kind() == Intent.Kind.OFF_TOPIC;
            meta.put("lang", lang);
            if (outOfScope && c.is("FINANCE")) {   // Finance has no view of anyone's training, their own included: refuse without offering another one
                audit.record(c, "AI_REFUSED", "chat", id, "OUT_OF_SCOPE", null, null, null); meta.put("refused", "OUT_OF_SCOPE");
                reply(c, em, exec, named.outside() ? Msg.f(lang, "I can't show a colleague's training. In the Finance role I only answer about approvals, budgets and training spend.")
                        : Msg.t(lang, "offtopic.FINANCE", Intent.refusal(c.role(), intent.kind())), meta, partial);
                return;
            }
            if (offTopic || parsed != null && "GREETING".equals(parsed.intent())) {
                if (offTopic) { audit.record(c, "AI_REFUSED", "chat", id, intent.kind().name(), null, null, null); meta.put("refused", intent.kind().name()); }
                String text = offTopic ? Msg.t(lang, "offtopic." + c.role(), Intent.refusal(c.role(), intent.kind())) + " " + Msg.t(lang, "offtopic.try", "Here is what I can help with.")
                        : Msg.t(lang, "greeting", "Hello. Ask me about training and compliance; here are a few places to start.");
                reply(c, em, exec, text, meta, partial);
                return;
            }
            if (outOfScope) { audit.record(c, "AI_REFUSED", "chat", id, "OUT_OF_SCOPE", null, null, null); meta.put("refused", "OUT_OF_SCOPE"); meta.put("suggestions", AssistantBlocks.refusalSuggestions(c.role())); parsed = null; }
            emit(em, "phase", Map.of("id", "PERMISSIONS", "label", "Checking your permissions…", "detail", c.is("EMPLOYEE") ? "your own data" : c.is("FINANCE") ? "paid requests and budget" : scope.activeVisible(c).size() + " people in your scope"));
            boolean why = Lang.has(Lang.norm(question), "WHY");
            List<String[]> plan = mention != null ? (why ? List.of(new String[]{"get_person_compliance", null}, new String[]{"get_status_reasons", null}) : Collections.singletonList(new String[]{"get_person_compliance", null})) : outOfScope ? scopedOverview(c.role()) : parsed != null ? parsed.plan() : c.is("FINANCE") ? financeDefault() : intent.plan();
            if (parsed != null && ("ASSIGN".equals(parsed.intent()) || "CREATE_COURSE".equals(parsed.intent()) || "EXPORT".equals(parsed.intent()))) plan = List.of();   // the action layer searches; a catalogue dump would be noise
            AssistantBlocks.Built built = AssistantBlocks.Built.empty();
            List<Map<String, Object>> steps = new ArrayList<>(); LinkedHashSet<String> evidence = new LinkedHashSet<>(); List<String> sentences = new ArrayList<>(); Map<String, Object> facts = new LinkedHashMap<>();
            Map<String, ToolResult> results = new LinkedHashMap<>(); String ref = null; int idx = 0;
            for (String[] p : plan.stream().limit(ChatService.MAX_STEPS).toList()) {
                if (stopped.contains(id)) break;
                String label = toolLabel(p[0]);
                emit(em, "phase", Map.of("id", "LOOKUP", "label", label + "…"));
                emit(em, "tool_start", Map.of("tool", p[0], "label", label, "index", idx));
                Map<String, Object> args = new LinkedHashMap<>(); if (p[1] != null) args.put("query", p[1]); args.put("limit", "search_training_catalogue".equals(p[0]) ? MAX_COURSE_CHOICES : TABLE_TOOLS.contains(p[0]) ? AssistantBlocks.MAX_ROWS : 5); if (mention != null) args.put("employeeId", mention.toString());
                args.put("lang", lang); if (parsed != null) toolArgs(parsed, args);
                long t0 = System.currentTimeMillis();
                Map<String, Object> step = new LinkedHashMap<>(); step.put("tool", p[0]); step.put("label", label);
                try {
                    ToolResult t = tools.call(c, p[0], args);
                    int records = t.evidenceIds().size();
                    step.put("status", "DONE"); step.put("availability", t.availability()); step.put("records", records); step.put("durationMs", System.currentTimeMillis() - t0);
                    evidence.addAll(t.evidenceIds()); sentences.add(t.summary()); String key = results.containsKey(p[0]) ? p[0] + "#" + idx : p[0];   // two lookups of one tool both reach the model
                    facts.put(key, factsFor(p[0], t)); results.put(key, t); ref = String.valueOf(t.referenceDate());
                    AssistantBlocks.add(c.role(), p[0], t, built);
                } catch (ApiException e) { step.put("status", "FAILED"); step.put("availability", "UNAVAILABLE"); step.put("error", e.code); step.put("records", 0); step.put("durationMs", System.currentTimeMillis() - t0); }
                steps.add(step); emit(em, "tool_end", step); idx++;
            }
            saveUsage(exec, meta, Usage.of(steps, ChatService.Phrasing.NOT_CALLED));
            if (stopped.contains(id)) { cancelled(exec, partial); emit(em, "error", Map.of("code", "STOPPED", "message", "Stopped", "retryable", true)); em.complete(); return; }
            emit(em, "phase", Map.of("id", "READING", "label", "Reading " + evidence.size() + (evidence.size() == 1 ? " record…" : " records…"), "records", evidence.size()));
            emit(em, "phase", Map.of("id", "WRITING", "label", "Writing the answer…"));
            String answer = sentences.isEmpty() ? Msg.t(lang, "nodata", "I could not find data you are authorized to see for that. Try one of the suggestions below.") : String.join(" ", sentences);
            String mode = "DETERMINISTIC";
            boolean topical = plan.stream().anyMatch(p -> "search_training_catalogue".equals(p[0]) && p[1] != null && !p[1].isBlank());
            Actions.Outcome outcome = flows.plan(c, parsed, results, question, mention);
            // the Training "remind everyone" card must not appear next to a card for one business unit
            if (parsed != null && "REMIND_BU".equals(parsed.intent()) && parsed.arg("bu") != null) results.remove("get_overdue_obligations");
            List<Map<String, Object>> actions = new ArrayList<>(outcome.actions);
            List<String> notes = new ArrayList<>();
            if (outcome.replace == null) {
                for (var a : propose(c, results, topical, lang, notes)) if (actions.stream().noneMatch(x -> x.get("kind").equals(a.get("kind")))) actions.add(a);
            }
            if (parsed != null && "COMPARE".equals(parsed.intent())) answer = compare(c, results, built, lang, answer);
            if (parsed != null && "FORECAST".equals(parsed.intent()) && Lang.norm(question).matches(".*\\b(q[1-4]|quarter\\w*|trimestre\\w*)\\b.*"))
                answer = Msg.f(lang, "The forecast is only available for the whole year, not per quarter.") + " " + answer;
            if (!notes.isEmpty()) answer = String.join(" ", notes) + " " + answer;
            String hint = courseHint(actions);
            if (hint != null) {
                answer = answer + " " + hint;
                // The choice card lists the same courses, so the table would only repeat them.
                if (actions.stream().anyMatch(a -> "CHOOSE_COURSE".equals(a.get("kind")))) built.blocks().removeIf(bl -> "Matching courses".equals(bl.get("title")));
            }
            if (outcome.replace != null) { answer = outcome.replace; built.blocks().clear(); }
            if (outcome.extra != null) answer = answer + " " + outcome.extra;
            if (outOfScope) answer = Msg.t(lang, "scope." + c.role(), scopeNote(c.role())) + " " + answer;
            built.followUps().addAll(outcome.followUps);
            // Model phrasing is skipped when an action is proposed or the text claims a write happened: the assistant must never say it did something it did not.
            ChatService.Phrasing model = outOfScope || outcome.replace != null || !notes.isEmpty() || mustStayExact(parsed, results) || actions.stream().anyMatch(a -> !"OPEN_VIEW".equals(a.get("kind"))) ? ChatService.Phrasing.NOT_CALLED : chat.phrase(question, Json.write(facts), answer);
            saveUsage(exec, meta, Usage.of(steps, model));
            String phrased = model.text();
            if (phrased != null && !WRITE_CLAIM.matcher(phrased).find()) { answer = phrased; mode = "MODEL"; }
            meta.put("context", context(mem, parsed, results, outcome));
            padFollowUps(c, built);
            AssistantBlocks.finish(built, question);
            AssistantBlocks.localize(built, lang);
            meta.put("steps", steps); meta.put("evidence", evidence); meta.put("evidenceCount", evidence.size()); meta.put("mode", mode); meta.put("aiModelAvailable", mode.equals("MODEL"));
            meta.put("period", "as of reference date"); meta.put("referenceDate", ref); meta.put("asOf", ref == null ? String.valueOf(data.get().config.referenceDate()) : ref);
            for (String t : chunks(answer)) {
                if (stopped.contains(id)) { cancelled(exec, partial); emit(em, "error", Map.of("code", "STOPPED", "message", "Stopped", "retryable", true)); em.complete(); return; }
                partial.append(t); emit(em, "token", Map.of("text", t)); pause();
            }
            Map<String, Object> pres = new LinkedHashMap<>(); pres.put("blocks", built.blocks()); pres.put("followUps", built.followUps()); pres.put("sources", built.sources());
            finish(c, em, exec, answer, meta, pres, actions, "COMPLETE");
        } catch (IOException e) {          // the client went away (Stop or navigation): keep what was streamed
            cancelled(exec, partial);
        } catch (Exception | LinkageError | StackOverflowError e) {   // an Error would otherwise vanish inside the pool and leave the stream open
            log.warn("Assistant stream failed", e);
            jdbc.update("update chat_message set content = ?, status = 'FAILED' where id = ? and status = 'PENDING'", "The assistant could not complete this request.", exec);
            try { emit(em, "error", Map.of("code", "AI_UNAVAILABLE", "message", "The assistant could not complete this request.", "retryable", true)); em.complete(); } catch (Exception ignore) { /* closed */ }
        } finally { stopped.remove(id); }
    }

    /** Answers the model must not reword: nothing was found (it would invent something), or a side by side comparison. */
    static boolean mustStayExact(Understand.Parsed parsed, Map<String, ToolResult> results) {
        if (parsed != null && List.of("COMPARE", "WHY_STATUS", "WEEK").contains(parsed.intent())) return true;
        return !results.isEmpty() && results.values().stream().allMatch(t -> !"AVAILABLE".equals(t.availability()) || t.data() == null || t.data() instanceof List<?> l && l.isEmpty());
    }

    /** What the model may see of a result. For the own compliance status only the official totals: a truncated list invites a wrong count. */
    static Object factsFor(String tool, ToolResult t) {
        Object data = firstRows(withoutPresentation(t.data()));
        if (!"get_my_compliance".equals(tool) || !(data instanceof Map<?, ?> m)) return data;
        Map<Object, Object> copy = new LinkedHashMap<>(m); copy.remove("obligations"); return copy;
    }

    @SuppressWarnings("unchecked")
    private static String oneDecimal(Object hours, String lang) {
        if (hours == null) return "—";
        var f = java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("fr".equals(lang) ? "fr" : "pt".equals(lang) ? "pt-PT" : "en"));
        f.setMaximumFractionDigits(1);
        return f.format(new java.math.BigDecimal(String.valueOf(hours)));
    }

    private String compare(Caller c, Map<String, ToolResult> results, AssistantBlocks.Built built, String lang, String fallback) {
        List<Map<String, Object>> found = results.values().stream().map(ToolResult::data).filter(d -> d instanceof Map<?, ?> m && Boolean.TRUE.equals(m.get("found"))).map(d -> (Map<String, Object>) d).toList();
        if (found.size() < 2) return fallback;
        built.blocks().clear(); built.blocks().add(AssistantBlocks.comparison(found, "/" + c.role().toLowerCase(Locale.ROOT), c.is("EMPLOYEE")));
        List<String> lines = found.stream().map(m -> Msg.f(lang, "“{0}”: {1}, {2} h, {3}", m.get("title"), m.get("provider") == null ? "—" : m.get("provider"), oneDecimal(m.get("durationHours"), lang),
                m.get("costEur") instanceof BigDecimal b && b.signum() > 0 ? b.stripTrailingZeros().toPlainString() + " €" : Msg.f(lang, "free"))).toList();
        return Msg.f(lang, "Comparing {0}.", Text.join(found.stream().map(m -> "“" + m.get("title") + "”").toList(), lang)) + " " + String.join("; ", lines) + ".";
    }

    /** Puts the usage in the answer's metadata and stores it at once, so a stopped or failed answer keeps what it spent. */
    private void saveUsage(UUID exec, Map<String, Object> meta, Usage usage) {
        meta.put("usage", usage.toMap(Props.amount(props.aiPriceInput), Props.amount(props.aiPriceOutput), Props.amount(props.aiEurRate)));
        jdbc.update("update chat_message set citations = coalesce(citations, '{}'::jsonb) || jsonb_build_object('usage', ?::jsonb) where id = ?", Json.write(meta.get("usage")), exec);
    }

    /** Everything an answer about to be deleted had spent, including what it had itself replaced. */
    private List<Object> spent(Object messageId) {
        String raw = jdbc.queryForObject("select citations::text from chat_message where id = ?", String.class, messageId);
        List<Object> out = new ArrayList<>();
        if (raw == null) return out;
        Map<?, ?> meta = Json.read(raw, LinkedHashMap.class);
        if (meta.get("replacedUsage") instanceof List<?> l) out.addAll(l);
        if (meta.get("usage") != null) out.add(meta.get("usage"));
        return out;
    }

    private void cancelled(UUID exec, StringBuilder partial) {
        jdbc.update("update chat_message set status = 'CANCELLED', content = ? where id = ? and status = 'PENDING'", partial.length() == 0 ? null : partial.toString(), exec);
    }

    private static List<String> chunks(String text) {
        String[] words = text.split("(?<=\\s)"); int per = Math.max(2, words.length / 60 + 1); List<String> out = new ArrayList<>();
        for (int i = 0; i < words.length; i += per) out.add(String.join("", Arrays.copyOfRange(words, i, Math.min(words.length, i + per))));
        return out;
    }
    private static void pause() { try { Thread.sleep(12); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    private void finish(Caller c, SseEmitter em, UUID exec, String answer, Map<String, Object> meta, Map<String, Object> pres, List<Map<String, Object>> actions, String status) throws IOException {
        String stored0 = jdbc.queryForObject("select citations::text from chat_message where id = ?", String.class, exec);
        if (stored0 != null && Json.read(stored0, LinkedHashMap.class).get("replacedUsage") != null) meta.put("replacedUsage", Json.read(stored0, LinkedHashMap.class).get("replacedUsage"));
        int n = jdbc.update("update chat_message set content = ?, citations = ?::jsonb, blocks = ?::jsonb, status = ? where id = ? and status = 'PENDING'", answer, Json.write(meta), Json.write(pres), status, exec);
        if (n == 0) { em.complete(); return; }
        UUID conv = jdbc.queryForObject("select conversation_id from chat_message where id = ?", UUID.class, exec);
        List<Map<String, Object>> stored = new ArrayList<>();
        resolveStale(c, conv);
        for (var a : actions) {
            var same = jdbc.queryForList("select id from assistant_action where conversation_id = ? and kind = ? and title = ? and status = 'PROPOSED'", UUID.class, conv, a.get("kind"), a.get("title"));
            if (!same.isEmpty()) {   // the same question again: move the open card to this answer instead of stacking a copy
                jdbc.update("update assistant_action set message_id = ?, payload = ?::jsonb where id = ?", exec, Json.write(a.get("payload")), same.get(0));
                stored.add(Map.of("id", same.get(0), "kind", a.get("kind"), "title", a.get("title"), "status", "PROPOSED"));
                continue;
            }
            UUID aid = UUID.randomUUID();
            jdbc.update("insert into assistant_action(id, conversation_id, message_id, owner_employee_id, owner_role, kind, title, payload) values (?,?,?,?,?,?,?,?::jsonb)", aid, conv, exec, c.employeeId(), c.role(), a.get("kind"), a.get("title"), Json.write(a.get("payload")));
            audit.record(c, "ASSISTANT_ACTION_PROPOSED", "assistant_action", aid.toString(), null, Map.of("kind", a.get("kind")));
            stored.add(Map.of("id", aid, "kind", a.get("kind"), "title", a.get("title"), "status", "PROPOSED"));
        }
        Map<String, Object> msg = new LinkedHashMap<>(); msg.put("id", exec); msg.put("role", "assistant"); msg.put("content", answer); msg.put("status", status); msg.put("meta", meta); msg.putAll(pres); msg.put("actions", stored);
        emit(em, "done", Map.of("message", msg));
        em.complete();
    }

    // ------------------------------------------------------------------ context, scope and cards
    private void reply(Caller c, SseEmitter em, UUID exec, String text, Map<String, Object> meta, StringBuilder partial) throws IOException {
        meta.put("mode", "DETERMINISTIC"); meta.put("steps", List.of()); meta.put("evidence", List.of()); meta.put("period", "not applicable");
        meta.put("suggestions", AssistantBlocks.refusalSuggestions(c.role())); meta.put("asOf", String.valueOf(data.get().config.referenceDate()));
        saveUsage(exec, meta, Usage.of(List.of(), ChatService.Phrasing.NOT_CALLED));
        for (String t : chunks(text)) { partial.append(t); emit(em, "token", Map.of("text", t)); pause(); }
        AssistantBlocks.Built b = AssistantBlocks.Built.empty(); padFollowUps(c, b);
        finish(c, em, exec, text, meta, Map.of("blocks", List.of(), "followUps", b.followUps(), "sources", List.of()), List.of(), "COMPLETE");
    }

    private record Named(UUID inScope, boolean outside) { static final Named NONE = new Named(null, false); }

    /** A colleague named in full. Someone the role may see becomes the subject; anyone else is out of scope. */
    private Named personNamed(Caller c, String question) {
        String q = " " + Lang.norm(question).replace("'s ", " ").replace("' ", " ").replaceAll("(?<= |^)[dl]'", "") + " ";
        Set<UUID> visible = c.is("EMPLOYEE") || c.is("FINANCE") ? Set.of() : scope.activeVisible(c);
        boolean outside = false;
        for (Emp e : data.get().employees.values()) {
            if (e.name() == null || e.name().indexOf(' ') < 0 || e.id().equals(c.employeeId()) || !q.contains(" " + Lang.norm(e.name()) + " ")) continue;
            if (visible.contains(e.id())) return new Named(e.id(), false);
            outside = true;
        }
        return new Named(null, outside);
    }

    /** "My colleague's training", "is João compliant?": a person's training asked without a full name. Money and approval questions are not that. */
    private boolean asksAboutSomeone(Caller c, String question) {
        String q = " " + Lang.norm(question).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
        if (!q.matches(".* (training|trainings|course|courses|formation|formations|formacao|formacoes|compliant|compliance|conforme|conformite|conformidade|certification|certifications|certificacao|certificacoes) .*")) return false;
        if (q.matches(".* (spend|spent|budget|cost|costs|approv\\w*|reject\\w*|request\\w*|pending|forecast|provider\\w*|depense\\w*|cout\\w*|valid\\w*|demande\\w*|gasto\\w*|orcamento|custo\\w*|aprov\\w*|pedido\\w*) .*")) return false;
        if (q.matches(".* (colleague|colleagues|coworker|teammate|collegue|collegues|colega|colegas) .*")) return true;
        return data.get().employees.values().stream().anyMatch(e -> e.name() != null && !e.id().equals(c.employeeId()) && e.name().indexOf(' ') > 2 && q.contains(" " + Lang.norm(e.name().substring(0, e.name().indexOf(' '))) + " "));
    }

    /** What the previous answer was about, so "that one", "the second" and "and for LCL?" work. */
    @SuppressWarnings("unchecked")
    private Understand.Memory memory(UUID conv, UUID current) {
        var rows = jdbc.queryForList("select citations::text from chat_message where conversation_id = ? and role = 'assistant' and status = 'COMPLETE' and id <> ? and citations->'context' is not null order by seq desc limit 1", String.class, conv, current);
        if (rows.isEmpty() || rows.get(0) == null) return Understand.Memory.EMPTY;
        Object o = Json.read(rows.get(0), LinkedHashMap.class).get("context");
        if (!(o instanceof Map<?, ?> m)) return Understand.Memory.EMPTY;
        return new Understand.Memory(m.get("requestIds") instanceof List<?> r ? (List<String>) r : List.of(), m.get("courseTitles") instanceof List<?> t ? (List<String>) t : List.of(),
                (String) m.get("intent"), (String) m.get("topic"), (String) m.get("bu"), (String) m.get("pending"));
    }

    private static Map<String, Object> context(Understand.Memory mem, Understand.Parsed parsed, Map<String, ToolResult> results, Actions.Outcome outcome) {
        List<String> ids = new ArrayList<>(), titles = new ArrayList<>();
        for (ToolResult t : results.values()) {
            if (!(t.data() instanceof Map<?, ?> m) || !(m.get("items") instanceof List<?> l)) continue;
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> row)) continue;
                Object rid = row.get("id") instanceof Map<?, ?> link ? link.get("text") : row.get("id");
                if (rid != null && String.valueOf(rid).matches("R\\d+") && ids.size() < 25) ids.add(String.valueOf(rid));
                if (row.get("title") != null && titles.size() < 10) titles.add(String.valueOf(row.get("title")));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("requestIds", ids.isEmpty() ? mem.requestIds() : ids); out.put("courseTitles", titles.isEmpty() ? mem.courseTitles() : titles);
        out.put("intent", parsed == null ? mem.intent() : parsed.intent()); out.put("topic", parsed == null ? mem.topic() : parsed.arg("topic"));
        out.put("bu", parsed == null || parsed.arg("bu") == null ? mem.bu() : parsed.arg("bu")); out.put("pending", outcome.pending);
        return out;
    }

    private Set<String> buNames() {
        Set<String> out = new HashSet<>(); for (Emp e : data.get().employees.values()) if (e.bu() != null) out.add(e.bu());
        return out;
    }

    private static void toolArgs(Understand.Parsed p, Map<String, Object> args) {
        if (p.args().get("requestIds") instanceof List<?> ids && !ids.isEmpty() && !p.plan().isEmpty() && Set.of("get_my_requests", "get_request_audit", "get_request_details").contains(p.plan().get(0)[0])) args.put("requestId", String.join(",", ids.stream().map(String::valueOf).toList()));
        for (String k : List.of("bu", "date", "month", "days")) if (p.args().get(k) != null) args.put(k, p.args().get(k).toString());
    }

    private static List<String[]> scopedOverview(String role) {
        String tool = switch (role) { case "MANAGER" -> "get_team_compliance"; case "EMPLOYEE" -> "get_my_compliance"; default -> "get_company_compliance"; };
        return Collections.singletonList(new String[]{tool, null});
    }
    private static List<String[]> financeDefault() { return List.of(new String[]{"get_pending_approvals", null}, new String[]{"get_budget_status", null}); }

    /** The question without the catalogue titles it names: quoted ones, and unquoted ones long enough to be unmistakable. */
    private String withoutCourseTitles(String question) {
        String out = question;
        for (var course : data.get().courses.values()) {
            String title = course.title() == null ? "" : course.title().strip();
            if (title.isEmpty()) continue;
            for (String quoted : new String[]{"“" + title + "”", "\"" + title + "\"", "« " + title + " »", "«" + title + "»"}) out = out.replace(quoted, " ");
            if (title.split("\\s+").length >= 4) out = out.replaceAll("(?iu)" + java.util.regex.Pattern.quote(title), " ");
        }
        return out;
    }

    private static String scopeNote(String role) {
        return role.equals("MANAGER") ? "I can only show you and your direct reports, not people or units outside your team. Here is your team:"
                : "I can only show your own training data, not other people's. Here is yours:";
    }

    /** At least two follow-up chips on every answer, none of them a question the app has nothing to show for. */
    private void padFollowUps(Caller c, AssistantBlocks.Built b) {
        b.followUps().removeIf(f -> "ask".equals(f.get("kind")) && !answerable(c, String.valueOf(f.get("label"))));
        List<String> spare = new ArrayList<>(AssistantBlocks.refusalSuggestions(c.role()));
        AssistantBlocks.starters(c.role()).values().forEach(spare::addAll);
        for (String q : spare) {
            if (b.followUps().stream().map(f -> f.get("label")).distinct().count() >= 3) break;
            if (b.followUps().stream().noneMatch(f -> q.equals(f.get("label"))) && answerable(c, q)) b.followUps().add(AssistantBlocks.ask(q));
        }
    }

    private static Object firstRows(Object data) {
        if (data instanceof List<?> l) return l.size() <= 5 ? l : Map.of("total", l.size(), "first", l.subList(0, 5));
        if (!(data instanceof Map<?, ?> m) || !(m.get("items") instanceof List<?> items) || items.size() <= 5) return data;
        Map<Object, Object> copy = new LinkedHashMap<>(m); copy.put("items", items.subList(0, 5)); copy.put("itemsTotal", items.size()); return copy;
    }

    private static Object withoutPresentation(Object data) {
        if (!(data instanceof Map<?, ?> m) || !m.containsKey("_present")) return data;
        Map<Object, Object> copy = new LinkedHashMap<>(m); copy.remove("_present"); return copy;
    }

    /** Marks cards that can no longer be confirmed as "Already done" or "No longer needed". */
    @SuppressWarnings("unchecked")
    private void resolveStale(Caller c, UUID conv) {
        for (var a : jdbc.queryForList("select id, kind, payload::text as payload from assistant_action where conversation_id = ? and owner_employee_id = ? and owner_role = ? and status = 'PROPOSED'", conv, c.employeeId(), c.role())) {
            Map<String, Object> note = flows.stale(c, (String) a.get("kind"), Json.read((String) a.get("payload"), LinkedHashMap.class));
            if (note != null) resolve(c, String.valueOf(a.get("id")), (String) a.get("kind"), note);
        }
    }
    private void resolve(Caller c, String id, String kind, Map<String, Object> note) {
        if (jdbc.update("update assistant_action set status = 'RESOLVED', result = ?::jsonb, decided_at = now() where id = ? and status = 'PROPOSED'", Json.write(note), parse(id)) > 0)
            audit.record(c, "ASSISTANT_ACTION_RESOLVED", "assistant_action", id, null, Map.of("kind", kind));
    }

    // ------------------------------------------------------------------ action proposals (nothing is written until the person confirms)
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> propose(Caller c, Map<String, ToolResult> results, boolean topical, String lang, List<String> notes) {
        List<Map<String, Object>> out = new ArrayList<>(); Snapshot s = data.get();
        ToolResult found = results.get("search_training_catalogue");
        if (c.is("EMPLOYEE") && topical && found != null && found.data() instanceof List<?> l && !l.isEmpty()) {
            List<Map<String, Object>> options = new ArrayList<>();
            for (Object o : l) {
                Course course = s.courses.get(String.valueOf(((Map<String, Object>) o).get("id")));
                if (course == null || !course.orderable() || hasOpenRequest(s, c, course)) continue;
                options.add(courseOption(course));
            }
            if (options.size() == 1) {
                Map<String, Object> pl = new LinkedHashMap<>(options.get(0)); pl.put("justification", "I would like to take “" + pl.get("title") + "”.");
                boolean free = Boolean.TRUE.equals(pl.get("free"));
                out.add(Map.of("kind", "REQUEST_COURSE", "title", free ? Msg.f(lang, "Enrol in “{0}”", pl.get("title")) : Msg.f(lang, "Request “{0}”", pl.get("title")), "payload", pl,
                        "hint", free ? Msg.f(lang, "It is free, so you can enrol below without approval.") : Msg.f(lang, "You can request it below.")));
            } else if (options.size() > 1) {
                boolean allFree = options.stream().allMatch(o -> Boolean.TRUE.equals(o.get("free")));
                out.add(Map.of("kind", "CHOOSE_COURSE", "title", allFree ? Msg.f(lang, "Choose a course to enrol in") : Msg.f(lang, "Choose a course to request"), "payload", Map.of("options", options),
                        "hint", allFree ? Msg.f(lang, "They are free: pick one below and you are enrolled straight away, with no approval.") : Msg.f(lang, "Pick the one you want below and I will submit the request.")));
            } else {
                out.add(Map.of("kind", "OPEN_VIEW", "title", Msg.f(lang, "Open my requests"), "payload", Map.of("route", "/employee/requests"), "hint", Msg.f(lang, "You already have a request for each of them ({0}).", l.stream().map(o -> openRequestId(s, c, String.valueOf(((Map<String, Object>) o).get("id")))).filter(Objects::nonNull).collect(java.util.stream.Collectors.joining(", ")))));
            }
        }
        ToolResult pend = results.get("get_my_pending_training");
        if (c.is("EMPLOYEE") && pend != null && pend.data() instanceof List<?> l) {
            for (Object o : l) {
                Map<String, Object> ob = (Map<String, Object>) o;
                Course course = "TRAINING".equals(ob.get("kind")) && ob.get("refId") != null ? s.courses.get(String.valueOf(ob.get("refId"))) : null;
                if (course == null || !course.orderable()) continue;
                boolean already = s.requests.values().stream().anyMatch(r -> r.employeeId().equals(c.employeeId()) && course.courseId().equals(r.courseId()) && Actions.counts(r.state()));
                if (already || enrolled(s, c, course)) continue;
                Map<String, Object> pl = new LinkedHashMap<>(); pl.put("courseId", course.courseId()); pl.put("title", course.title()); pl.put("costEur", course.cost() == null ? BigDecimal.ZERO : course.cost());
                pl.put("free", com.klx.learninghub.api.LearningController.isFree(course));
                pl.put("durationHours", course.hours() == null ? BigDecimal.ZERO : course.hours().setScale(2, java.math.RoundingMode.HALF_UP)); pl.put("justification", "Mandatory training: " + course.title() + (ob.get("deadline") == null ? "" : " (due " + ob.get("deadline") + ")"));
                out.add(Map.of("kind", "REQUEST_COURSE", "title", Boolean.TRUE.equals(pl.get("free")) ? Msg.f(lang, "Enrol in “{0}”", course.title()) : Msg.f(lang, "Request “{0}”", course.title()), "payload", pl));
                break;
            }
        }
        ToolResult nc = results.get("get_team_non_compliant_employees");
        if (c.is("MANAGER") && nc != null && nc.data() instanceof List<?> l && !l.isEmpty()) {
            List<String> ids = new ArrayList<>(), names = new ArrayList<>();
            for (Object o : l) { Map<String, Object> p = (Map<String, Object>) o; ids.add(String.valueOf(p.get("id"))); names.add(String.valueOf(p.get("name"))); }
            // people already reminded inside the reminder interval are not offered again
            List<Map<String, Object>> due = (List<Map<String, Object>>) reminders.bulk(c, new ReminderController.BulkBody("PREVIEW", ids)).get("recipients");
            List<Map<String, Object>> open = due.stream().filter(t -> !Boolean.TRUE.equals(t.get("alreadyToday"))).toList();
            if (open.size() < due.size()) {
                notes.add(Msg.f(lang, open.isEmpty() ? "{0} person(s) were just reminded, inside the reminder interval, so I am not offering to remind them again." : "{0} person(s) were just reminded and are left out.", due.size() - open.size()));
                ids = open.stream().map(t -> String.valueOf(t.get("employeeId"))).toList(); names = open.stream().map(t -> String.valueOf(t.get("name"))).toList();
            }
            if (!ids.isEmpty()) out.add(Map.of("kind", "REMIND_PEOPLE", "title", Msg.f(lang, "Remind {0} people with overdue training", ids.size()), "payload", Map.of("employeeIds", ids, "names", names)));
        }
        ToolResult od = results.get("get_overdue_obligations");
        if (c.is("TRAINING") && od != null && od.data() instanceof Map<?, ?> m && m.get("total") instanceof Number t && t.longValue() > 0)
        {
            Map<String, Object> pv = reminders.bulk(c, new ReminderController.BulkBody("PREVIEW", List.of()));
            long cnt = ((Number) pv.get("count")).longValue(), skip = ((Number) pv.get("willSkip")).longValue();
            if (skip > 0) notes.add(Msg.f(lang, skip == cnt ? "{0} person(s) were just reminded, inside the reminder interval, so I am not offering to remind them again." : "{0} person(s) were just reminded and are left out.", skip));
            if (skip < cnt) out.add(Map.of("kind", "REMIND_PEOPLE", "title", Msg.f(lang, "Remind {0} people with overdue training", cnt - skip), "payload", Map.of("employeeIds", List.of(), "names", List.of(), "scope", "ALL_OVERDUE", "expectedCount", cnt)));
        }
        if (!c.is("EMPLOYEE") && (nc != null || od != null)) out.add(Map.of("kind", "OPEN_VIEW", "title", Msg.f(lang, "Open the non-compliant view"), "payload", Map.of("route", "/" + c.role().toLowerCase(Locale.ROOT) + "/compliance?status=NON_COMPLIANT")));
        return out;
    }

    static final int MAX_COURSE_CHOICES = 10;

    /** Already enrolled in, or already assigned, so there is nothing to ask for. */
    private static boolean enrolled(Snapshot s, Caller c, Course course) {
        return s.assignments.stream().anyMatch(a -> a.employeeId().equals(c.employeeId()) && course.courseId().equals(a.courseId()) && "ACTIVE".equals(a.state()) && !"RECOMMENDED".equals(a.type()));
    }

    private static boolean hasOpenRequest(Snapshot s, Caller c, Course course) {
        if (com.klx.learninghub.api.LearningController.isFree(course) && enrolled(s, c, course)) return true;
        return s.requests.values().stream().anyMatch(r -> r.employeeId().equals(c.employeeId()) && course.courseId().equals(r.courseId()) && Actions.counts(r.state()));
    }

    private static String openRequestId(Snapshot s, Caller c, String courseId) {
        return s.requests.values().stream().filter(r -> r.employeeId().equals(c.employeeId()) && courseId.equals(r.courseId()) && Actions.counts(r.state())).map(Request::requestId).findFirst().orElse(null);
    }

    private static Map<String, Object> courseOption(Course course) {
        Map<String, Object> o = new LinkedHashMap<>(); o.put("courseId", course.courseId()); o.put("title", course.title()); o.put("provider", course.provider());
        o.put("costEur", course.cost() == null ? BigDecimal.ZERO : course.cost());
        o.put("durationHours", course.hours() == null ? BigDecimal.ZERO : course.hours().setScale(2, java.math.RoundingMode.HALF_UP));
        o.put("free", com.klx.learninghub.api.LearningController.isFree(course));
        o.put("durationKnown", course.hours() != null);   // a missing duration is shown as missing, not as 0 h
        return o;
    }

    private static String courseHint(List<Map<String, Object>> actions) {
        return actions.stream().map(a -> (String) a.get("hint")).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private Map<String, Object> action(Caller c, String idStr, boolean forUpdate) {
        var rows = jdbc.queryForList("select a.id, a.kind, a.title, a.status, a.payload::text as payload, a.owner_employee_id, a.owner_role, a.result::text as result from assistant_action a join chat_conversation v on v.id = a.conversation_id where a.id = ? and not v.deleted", parse(idStr));
        if (rows.isEmpty()) throw ApiException.notFound();
        var r = rows.get(0);
        if (!c.employeeId().equals(r.get("owner_employee_id")) || !c.role().equals(r.get("owner_role"))) { audit.deny(c, "ASSISTANT_ACCESS_DENIED", "assistant_action", idStr); throw ApiException.notFound(); }
        return r;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> preview(Caller c, String id) {
        var a = action(c, id, false); Map<String, Object> pl = Json.read((String) a.get("payload"), LinkedHashMap.class);
        Map<String, Object> out = actionView(a); out.put("payload", pl);
        switch ((String) a.get("kind")) {
            case "REQUEST_COURSE" -> {
                BigDecimal cost = new BigDecimal(String.valueOf(pl.get("costEur")));
                Course course = data.get().courses.get(String.valueOf(pl.get("courseId")));
                boolean free = com.klx.learninghub.api.LearningController.isFree(course);
                pl.put("free", free);
                if (free) out.put("button", "Enrol");
                java.time.LocalDate before = course == null ? null : com.klx.learninghub.api.LearningController.lastCompletion(data.get(), c.employeeId(), course.courseId());
                if (before != null) out.put("completedBefore", before.toString());
                List<String> ns = new ArrayList<>(List.of(free ? "This course is free: you are enrolled straight away, with no approval." : "This request costs " + cost.toPlainString() + " € and needs your manager, Training and Finance to approve it.", "Nothing is submitted until you confirm."));
                if (before != null) ns.add(0, "You completed it on " + before + ". Enrolling again starts a new attempt; that completion still counts.");
                out.put("notes", ns);
            }
            case "CHOOSE_COURSE" -> out.put("notes", List.of("Free courses are enrolled straight away, with no approval; paid ones need your manager, Training and Finance.", "Nothing is submitted until you choose a course and confirm."));
            case "REMIND_PEOPLE" -> {
                List<String> ids = (List<String>) pl.get("employeeIds");
                Map<String, Object> pv = reminders.bulk(c, new ReminderController.BulkBody("PREVIEW", ids));
                out.put("preview", Map.of("count", pv.get("count"), "willSkip", pv.get("willSkip"), "recipients", pv.get("recipients")));
                out.put("notes", List.of("People already reminded inside the reminder interval are skipped.", "Nothing is sent until you confirm."));
            }
            case "OPEN_VIEW" -> out.put("notes", List.of("This only opens a screen; nothing is changed."));
            default -> out.putAll(flows.preview((String) a.get("kind"), pl));
        }
        return out;
    }

    public Map<String, Object> confirm(Caller c, String id, ConfirmBody body) {
        var a = action(c, id, true);
        if ("PROPOSED".equals(a.get("status"))) {
            if (Actions.OWN_KINDS.contains((String) a.get("kind"))) {
                @SuppressWarnings("unchecked") Map<String, Object> current = Json.read((String) a.get("payload"), LinkedHashMap.class);
                Map<String, Object> note = flows.stale(c, (String) a.get("kind"), current);
                if (note != null) {
                    resolve(c, id, (String) a.get("kind"), note);
                    throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "ACTION_STALE", String.valueOf(note.get("note")), Map.of("route", String.valueOf(note.get("route"))));
                }
            } else precheck(c, a, body);
        }
        String chosen = "CHOOSE_ASSIGNMENT".equals(a.get("kind")) && "PROPOSED".equals(a.get("status")) ? chosenCourse(a, body) : null;
        List<String> selected = "BULK_DECIDE".equals(a.get("kind")) && "PROPOSED".equals(a.get("status")) ? selectedRequests(a, body) : null;
        int claimed = jdbc.update("update assistant_action set status = 'CONFIRMED', decided_at = now() where id = ? and status = 'PROPOSED'", parse(id));
        if (claimed == 0) throw ApiException.conflict("ACTION_ALREADY_DECIDED", "This action was already " + String.valueOf(a.get("status")).toLowerCase(Locale.ROOT));
        @SuppressWarnings("unchecked") Map<String, Object> pl = Json.read((String) a.get("payload"), LinkedHashMap.class);
        Map<String, Object> result = new LinkedHashMap<>();
        if (chosen != null) pl.put("courseId", chosen);
        if (selected != null) { pl.put("selected", selected); pl.put("decision", body.decision()); }
        try {
            switch ((String) a.get("kind")) {
                case "REQUEST_COURSE" -> {
                    Course course = data.get().courses.get(String.valueOf(pl.get("courseId")));
                    if (com.klx.learninghub.api.LearningController.isFree(course)) { enrolled(c, course, result); break; }
                    String just = body != null && body.justification() != null && !body.justification().isBlank() ? body.justification().strip() : String.valueOf(pl.get("justification"));
                    var r = workflow.create(c, "assistant-" + id, new WorkflowController.TrainingRequestBody(String.valueOf(pl.get("courseId")), null, new BigDecimal(String.valueOf(pl.get("costEur"))), new BigDecimal(String.valueOf(pl.get("durationHours"))), just, null));
                    result.put("requestId", r.get("id")); result.put("route", "/employee/requests/" + r.get("id")); result.put("nextApprover", "MANAGER"); result.put("expectedDays", workflow.slaDays());
                }
                case "CHOOSE_COURSE" -> {
                    Course course = data.get().courses.get(body.courseId());   // precheck guarantees a listed, still-orderable course
                    if (com.klx.learninghub.api.LearningController.isFree(course)) { enrolled(c, course, result); break; }
                    String just = body.justification() != null && !body.justification().isBlank() ? body.justification().strip() : "I would like to take “" + course.title() + "”.";
                    Map<String, Object> o = courseOption(course);
                    var r = workflow.create(c, "assistant-" + id, new WorkflowController.TrainingRequestBody(course.courseId(), null, (BigDecimal) o.get("costEur"), (BigDecimal) o.get("durationHours"), just, null));
                    result.put("requestId", r.get("id")); result.put("route", "/employee/requests/" + r.get("id")); result.put("nextApprover", "MANAGER"); result.put("expectedDays", workflow.slaDays()); result.put("courseId", course.courseId()); result.put("title", course.title());
                }
                case "REMIND_PEOPLE" -> {
                    @SuppressWarnings("unchecked") List<String> ids = (List<String>) pl.get("employeeIds");
                    var r = reminders.bulk(c, new ReminderController.BulkBody("SEND", ids));
                    result.put("sent", r.get("sent")); result.put("skipped", r.get("skipped")); result.put("count", r.get("count"));
                }
                case "OPEN_VIEW" -> result.put("route", pl.get("route"));
                default -> result.putAll(flows.execute(c, id, (String) a.get("kind"), pl, body == null || body.justification() == null ? null : body.justification().strip()));
            }
        } catch (RuntimeException ex) {
            String code = ex instanceof ApiException ae ? ae.code : "INTERNAL"; String msg = ex instanceof ApiException ? String.valueOf(ex.getMessage()) : "The action could not be completed";
            jdbc.update("update assistant_action set status = 'FAILED', result = ?::jsonb where id = ?", Json.write(Map.of("error", code, "message", msg)), parse(id));
            audit.record(c, "ASSISTANT_ACTION_FAILED", "assistant_action", id, null, Map.of("kind", a.get("kind"), "code", code));
            if (ex instanceof ApiException ae && ae.status == org.springframework.http.HttpStatus.CONFLICT)
                throw new ApiException(ae.status, ae.code, "Someone changed this in the meantime: " + ae.getMessage(), Map.of("route", "/" + c.role().toLowerCase(Locale.ROOT) + (c.is("EMPLOYEE") ? "/requests" : "/approvals")));
            throw ex;
        }
        jdbc.update("update assistant_action set result = ?::jsonb where id = ?", Json.write(result), parse(id));
        audit.record(c, "ASSISTANT_ACTION_CONFIRMED", "assistant_action", id, null, Map.of("kind", a.get("kind"), "result", result));
        Map<String, Object> out = new LinkedHashMap<>(); out.put("id", id); out.put("kind", a.get("kind")); out.put("status", "CONFIRMED"); out.put("result", result);
        return out;
    }

    /** The ticked requests of a decision card: listed ones only, zero-cost only for approval, with a reason for rejection. */
    @SuppressWarnings("unchecked")
    private List<String> selectedRequests(Map<String, Object> a, ConfirmBody body) {
        String decision = body == null ? null : body.decision();
        if (!"APPROVED".equals(decision) && !"REJECTED".equals(decision)) throw invalid("decision", "Choose approve or reject");
        if ("REJECTED".equals(decision) && (body.justification() == null || body.justification().strip().length() < 3)) throw invalid("justification", "A reason is required when rejecting a request");
        Map<String, Object> pl = Json.read((String) a.get("payload"), LinkedHashMap.class);
        List<String> wanted = body.requestIds() == null ? List.of() : body.requestIds();
        List<String> ids = ((List<Map<String, Object>>) pl.get("rows")).stream().filter(r -> wanted.contains(String.valueOf(r.get("id"))) && ("REJECTED".equals(decision) || Boolean.TRUE.equals(r.get("zeroCost"))))
                .map(r -> String.valueOf(r.get("id"))).toList();
        if (ids.isEmpty()) throw invalid("requestIds", "APPROVED".equals(decision) ? "Select at least one zero-cost request" : "Select at least one request");
        return ids;
    }
    private static ApiException invalid(String field, String message) { return new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", message, Map.of(field, message)); }

    /** The course picked on an assignment chooser: it must be one that was listed and is still orderable. */
    @SuppressWarnings("unchecked")
    private String chosenCourse(Map<String, Object> a, ConfirmBody body) {
        Map<String, Object> pl = Json.read((String) a.get("payload"), LinkedHashMap.class);
        String chosen = body == null ? null : body.courseId();
        if (chosen == null || ((List<Map<String, Object>>) pl.get("options")).stream().noneMatch(o -> chosen.equals(String.valueOf(o.get("courseId")))))
            throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Choose one of the listed courses", Map.of("courseId", "Choose one of the listed courses"));
        Course course = data.get().courses.get(chosen);
        if (course == null || !course.orderable()) throw ApiException.conflict("COURSE_NOT_AVAILABLE", "This course can no longer be assigned");
        return chosen;
    }

    private void enrolled(Caller c, Course course, Map<String, Object> result) {
        var e = learning.enrolFree(c, course.courseId());
        result.put("enrolled", true); result.put("courseId", course.courseId()); result.put("title", course.title()); result.put("enrolmentId", e.get("id")); result.put("route", "/employee/training");
    }

    /** Re-validates just before the write, so a stale proposal cannot duplicate a request or reach a different audience than the one previewed. */
    @SuppressWarnings("unchecked")
    private void precheck(Caller c, Map<String, Object> a, ConfirmBody body) {
        Map<String, Object> pl = Json.read((String) a.get("payload"), LinkedHashMap.class);
        if ("CHOOSE_COURSE".equals(a.get("kind"))) {
            String chosen = body == null ? null : body.courseId();
            boolean listed = chosen != null && ((List<Map<String, Object>>) pl.get("options")).stream().anyMatch(o -> chosen.equals(String.valueOf(o.get("courseId"))));
            if (!listed) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Choose one of the listed courses", Map.of("courseId", "Choose one of the listed courses"));
            Course course = data.get().courses.get(chosen);
            if (course == null || !course.orderable()) throw ApiException.conflict("COURSE_NOT_AVAILABLE", "This course can no longer be requested");
            Integer open = jdbc.queryForObject("select count(*) from training_request where employee_id = ? and course_id = ? and state not in ('REJECTED','WITHDRAWN')", Integer.class, c.employeeId(), chosen);
            if (open != null && open > 0) throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "REQUEST_ALREADY_EXISTS", "You already have a request for this course", Map.of("route", "/employee/requests"));
            if (com.klx.learninghub.api.LearningController.isFree(course) && enrolled(data.get(), c, course)) throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "ALREADY_ENROLLED", "You are already enrolled in this course", Map.of("route", "/employee/training"));
        } else if ("REQUEST_COURSE".equals(a.get("kind"))) {
            Course course = data.get().courses.get(String.valueOf(pl.get("courseId")));
            if (com.klx.learninghub.api.LearningController.isFree(course) && enrolled(data.get(), c, course)) throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "ALREADY_ENROLLED", "You are already enrolled in this course", Map.of("route", "/employee/training"));
            Integer open = jdbc.queryForObject("select count(*) from training_request where employee_id = ? and course_id = ? and state not in ('REJECTED','WITHDRAWN')", Integer.class, c.employeeId(), String.valueOf(pl.get("courseId")));
            if (open != null && open > 0) throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "REQUEST_ALREADY_EXISTS", "You already have a request for this course", Map.of("route", "/employee/requests"));
        } else if ("REMIND_PEOPLE".equals(a.get("kind")) && ((List<String>) pl.get("employeeIds")).isEmpty() && pl.get("expectedCount") != null) {
            Object now = reminders.bulk(c, new ReminderController.BulkBody("PREVIEW", List.of())).get("count");
            if (!String.valueOf(now).equals(String.valueOf(pl.get("expectedCount")))) throw ApiException.conflict("AUDIENCE_CHANGED", "The list of recipients changed since the preview (" + pl.get("expectedCount") + " then, " + now + " now). Ask again to get a fresh proposal.");
        }
    }

    public Map<String, Object> dismiss(Caller c, String id) {
        var a = action(c, id, true);
        int n = jdbc.update("update assistant_action set status = 'DISMISSED', decided_at = now() where id = ? and status = 'PROPOSED'", parse(id));
        if (n == 0) throw ApiException.conflict("ACTION_ALREADY_DECIDED", "This action was already " + String.valueOf(a.get("status")).toLowerCase(Locale.ROOT));
        audit.record(c, "ASSISTANT_ACTION_DISMISSED", "assistant_action", id, null, Map.of("kind", a.get("kind")));
        return Map.of("id", id, "status", "DISMISSED");
    }
}
