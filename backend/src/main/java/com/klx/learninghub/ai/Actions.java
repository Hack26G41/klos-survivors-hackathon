package com.klx.learninghub.ai;

import com.klx.learninghub.ai.ToolGateway.ToolResult;
import com.klx.learninghub.api.*;
import com.klx.learninghub.common.ApiException;
import com.klx.learninghub.common.AuditService;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The assistant's state-changing actions: propose (a card), preview, execute after Confirm, and detect that a card is stale.
 * Nothing is written here without a Confirm, and every write goes through the same endpoint method as the screen, so
 * validation, permissions, notifications and audit events are identical.
 */
@Component
public class Actions {
    private final DataService data; private final ScopeService scope; private final ComplianceEngine engine; private final JdbcTemplate jdbc; private final AuditService audit;
    private final WorkflowController workflow; private final LearningController learning; private final DelegationController delegations;
    private final CatalogueController catalogue; private final ReminderController reminders; private final ReminderService delivery; private final NotificationService notes; private final com.klx.learninghub.career.CareerService career;

    public Actions(DataService data, ScopeService scope, ComplianceEngine engine, JdbcTemplate jdbc, AuditService audit, WorkflowController workflow, LearningController learning,
                   DelegationController delegations, CatalogueController catalogue, ReminderController reminders, ReminderService delivery, NotificationService notes, com.klx.learninghub.career.CareerService career) {
        this.career = career;
        this.data = data; this.scope = scope; this.engine = engine; this.jdbc = jdbc; this.audit = audit; this.workflow = workflow; this.learning = learning;
        this.delegations = delegations; this.catalogue = catalogue; this.reminders = reminders; this.delivery = delivery; this.notes = notes;
    }

    /** What a question led to: cards to show, text added to the answer, or text replacing it, plus the question now pending. */
    public static final class Outcome {
        public final List<Map<String, Object>> actions = new ArrayList<>();
        public final List<Map<String, Object>> followUps = new ArrayList<>();
        public String extra, replace, pending;
        Outcome say(String s) { replace = s; return this; }
        Outcome add(String s) { extra = extra == null ? s : extra + " " + s; return this; }
    }

    static final Set<String> OWN_KINDS = Set.of("WITHDRAW_REQUEST", "APPROVE_REQUEST", "REJECT_REQUEST", "BULK_APPROVE", "BULK_DECIDE", "ASSIGN_COURSE", "CHOOSE_ASSIGNMENT", "DELEGATE", "SWITCH_ROLE", "SET_REMINDER", "REQUEST_PLAN", "REQUEST_RENEWAL", "CREATE_COURSE", "SEND_REPORT", "START_CAREER_PATH", "ASSIGN_ONBOARDING", "DRAFT_COURSE");

    /** A request that still counts: rejected and withdrawn requests may be submitted again. */
    public static boolean counts(String state) { return !"REJECTED".equals(state) && !"WITHDRAWN".equals(state); }

    private static Map<String, Object> map(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }
    private static Map<String, Object> card(String kind, String title, Map<String, Object> payload) { return map("kind", kind, "title", title, "payload", payload); }
    private static Map<String, Object> ask(String q) { return map("kind", "ask", "label", q); }
    private static Map<String, Object> open(String label, String route) { return map("kind", "open", "label", label, "route", route); }
    private static String eur(BigDecimal v) { return v == null || v.signum() == 0 ? "0 €" : v.stripTrailingZeros().toPlainString() + " €"; }
    @SuppressWarnings("unchecked") private static List<String> strings(Object o) { return o instanceof List<?> l ? (List<String>) l : List.of(); }
    @SuppressWarnings("unchecked") private static List<Map<String, Object>> items(Map<String, ToolResult> r, String tool) {
        ToolResult t = r.get(tool);
        if (t == null || !(t.data() instanceof Map<?, ?> m) || !(m.get("items") instanceof List<?> l)) return List.of();
        return (List<Map<String, Object>>) l;
    }

    private String title(Snapshot s, Request r) {
        if (r.courseId() != null && s.courses.containsKey(r.courseId())) return s.courses.get(r.courseId()).title();
        return s.certs.stream().filter(k -> Objects.equals(k.certId(), r.certificationId())).map(Cert::name).findFirst().orElse(r.requestId());
    }

    private String roleName(String role) { return switch (role) { case "MANAGER" -> "Manager"; case "TRAINING" -> "Training"; case "FINANCE" -> "Finance"; default -> "Employee"; }; }
    public List<String> rolesOf(Caller c) { return jdbc.queryForList("select role from user_role where user_id = ?", String.class, c.userId()); }

    // ------------------------------------------------------------------ propose
    public Outcome plan(Caller c, Understand.Parsed p, Map<String, ToolResult> results, String question, UUID mention) {
        Outcome o = new Outcome(); if (p == null) return o;
        switch (p.intent()) {
            case "SWITCH_ROLE" -> switchRole(c, p, o);
            case "WITHDRAW" -> withdraw(c, p, results, o);
            case "APPROVE", "REJECT" -> decide(c, p, results, o);
            case "BULK_APPROVE" -> bulk(c, p, results, o);
            case "APPROVALS" -> queue(p, results, o);
            case "WEEK" -> {
                if (!c.is("EMPLOYEE")) queue(p, results, o);
                else o.followUps.add(ask("Remind me 1 day before my next deadline"));
            }
            case "ASSIGN" -> assign(c, p, question, mention, o);
            case "DELEGATE" -> delegate(c, question, o);
            case "SET_REMINDER" -> remindMe(c, p, o);
            case "GOAL_PLAN" -> goal(c, p, results, o);
            case "CERTS" -> renewal(c, p.lang(), o);
            case "CREATE_COURSE" -> createCourse(p, question, o);
            case "CAREER_PLAN" -> careerPlan(p, results, o);
            case "ONBOARDING" -> onboardingCard(c, p, results, o);
            case "DRAFT_COURSE", "WORKFORCE" -> draftCard(c, p, results, o);
            case "SEND_REPORT" -> report(c, p, results, o);
            case "REMIND_BU" -> remindBu(c, p, o);
            case "EXPORT" -> {
                o.say(Msg.t(p.lang(), "export.where", "I do not create files in the chat; the CSV export is on the screen below."));
                o.followUps.add(c.is("FINANCE") ? open("Open spend history", "/finance/history") : open("Open reports and export", "/training/reports"));
            }
            default -> {}
        }
        return o;
    }

    private void switchRole(Caller c, Understand.Parsed p, Outcome o) {
        String target = p.arg("targetRole"), lang = p.lang(); List<String> mine = rolesOf(c);
        if (!mine.contains(target)) {
            o.say(Msg.t(lang, "role.missing", "Your account does not have the {0} role, so I can only answer as {1}. I can still help with what this role can see.", roleName(target), roleName(c.role())));
            return;
        }
        o.say(Msg.t(lang, "role.switch", "That belongs to the {0} role. Switch below; it starts a new conversation so the two scopes are never mixed.", roleName(target)));
        o.actions.add(card("SWITCH_ROLE", Msg.t(lang, "role.title", "Switch to {0}", roleName(target)), map("targetRole", target)));
    }

    private void withdraw(Caller c, Understand.Parsed p, Map<String, ToolResult> results, Outcome o) {
        String lang = p.lang(); Snapshot s = data.get();
        List<Map<String, Object>> found = items(results, "get_my_requests");
        List<Map<String, Object>> pending = found.stream().filter(m -> "PENDING".equals(m.get("state"))).toList();
        int ord = p.args().get("ordinal") instanceof Integer i ? i : 0;
        if (ord != 0 && !pending.isEmpty()) { int i = ord < 0 ? pending.size() - 1 : ord - 1; if (i >= 0 && i < pending.size()) pending = List.of(pending.get(i)); }
        if (pending.isEmpty()) {
            if (!found.isEmpty()) o.say(found.stream().limit(3).map(m -> "WITHDRAWN".equals(String.valueOf(m.get("state"))) ? Msg.t(lang, "withdraw.already", "{0} is already withdrawn.", m.get("id")) : Msg.t(lang, "withdraw.notpending", "{0} can no longer be withdrawn: it is {1}.", m.get("id"), String.valueOf(m.get("state")).toLowerCase(Locale.ROOT))).collect(Collectors.joining(" ")));
            else {
                String mine = s.requests.values().stream().filter(r -> r.employeeId().equals(c.employeeId()) && "PENDING".equals(r.state())).limit(5).map(r -> r.requestId() + " “" + title(s, r) + "”").collect(Collectors.joining(", "));
                o.say(mine.isEmpty() ? Msg.t(lang, "withdraw.nothing", "You have no pending request to withdraw.") : Msg.t(lang, "withdraw.which", "I could not match that. Your pending requests are: {0}. Which one should I withdraw?", mine));
            }
            return;
        }
        for (var m : pending.stream().limit(3).toList()) o.actions.add(card("WITHDRAW_REQUEST", Msg.t(lang, "withdraw.title", "Withdraw {0}", m.get("id")), map("requestId", m.get("id"), "title", m.get("courseTitle"))));
        o.say(pending.size() == 1 ? Msg.t(lang, "withdraw.found", "I can withdraw {0} “{1}” (pending). Confirm below.", pending.get(0).get("id"), pending.get(0).get("courseTitle"))
                : Msg.t(lang, "withdraw.several", "{0} pending requests match. Confirm the one you want to withdraw.", pending.size()));
    }

    private void decide(Caller c, Understand.Parsed p, Map<String, ToolResult> results, Outcome o) {
        String lang = p.lang(); boolean reject = p.intent().equals("REJECT");
        List<Map<String, Object>> queue = items(results, "get_pending_approvals");
        List<String> ids = strings(p.args().get("requestIds"));
        if (ids.isEmpty()) {
            o.say(queue.isEmpty() ? Msg.t(lang, "approvals.none", "Nothing is waiting for your decision.") : Msg.t(lang, "decide.which", "Which request do you mean? Waiting for you: {0}.", queue.stream().limit(5).map(m -> String.valueOf(m.get("id"))).collect(Collectors.joining(", "))));
            return;
        }
        List<Map<String, Object>> match = queue.stream().filter(m -> ids.contains(String.valueOf(m.get("id")))).toList();
        List<String> missing = ids.stream().filter(i -> match.stream().noneMatch(m -> i.equals(m.get("id")))).toList();
        if (!missing.isEmpty()) o.add(Msg.t(lang, "decide.notqueue", "{0} is not waiting for your decision (already decided, at another stage or outside your scope).", String.join(", ", missing)));
        if (match.isEmpty()) { o.say(o.extra + " " + (queue.isEmpty() ? Msg.t(lang, "approvals.none", "Nothing is waiting for your decision.") : Msg.t(lang, "decide.which", "Which request do you mean? Waiting for you: {0}.", queue.stream().limit(5).map(m -> String.valueOf(m.get("id"))).collect(Collectors.joining(", "))))); o.extra = null; return; }
        String reason = p.arg("reason");
        if (reject && (reason == null || reason.strip().length() < 3)) {
            String id = String.valueOf(match.get(0).get("id"));
            o.pending = "REJECT:" + id;
            o.say(Msg.t(lang, "reject.reason", "What is the reason for rejecting {0}? Type it and I will prepare the confirmation.", id));
            return;
        }
        for (var m : match.stream().limit(5).toList()) {
            Map<String, Object> pl = map("requestId", m.get("id"), "version", m.get("version"), "title", m.get("courseTitle"), "person", m.get("employeeName"), "costEur", m.get("costEur"));
            if (reject) pl.put("comment", reason.strip());
            o.actions.add(card(reject ? "REJECT_REQUEST" : "APPROVE_REQUEST", Msg.t(lang, reject ? "reject.title" : "approve.title", reject ? "Reject {0}" : "Approve {0}", m.get("id")), pl));
        }
        o.say((o.extra == null ? "" : o.extra + " ") + match.stream().map(m -> m.get("id") + ": " + m.get("courseTitle") + " (" + m.get("employeeName") + ", " + eur(new BigDecimal(String.valueOf(m.get("costEur") == null ? 0 : m.get("costEur")))) + ")").collect(Collectors.joining("; "))
                + ". " + Msg.t(lang, "confirm.below", "Confirm below."));
        o.extra = null;
    }

    private void bulk(Caller c, Understand.Parsed p, Map<String, ToolResult> results, Outcome o) {
        String lang = p.lang();
        List<Map<String, Object>> queue = items(results, "get_pending_approvals");
        List<String> ids = strings(p.args().get("requestIds"));
        boolean zeroAsked = Boolean.TRUE.equals(p.args().get("zeroCostOnly"));
        List<Map<String, Object>> pool = !zeroAsked && !ids.isEmpty() ? queue.stream().filter(m -> ids.contains(String.valueOf(m.get("id")))).toList() : queue;
        List<Map<String, Object>> zero = pool.stream().filter(m -> Boolean.TRUE.equals(m.get("zeroCost"))).toList();
        long paid = pool.size() - zero.size();
        String excluded = paid > 0 ? " " + Msg.t(lang, "bulk.excluded", "{0} paid request(s) are not included; decide those one by one.", paid) : "";
        if (zero.isEmpty()) { o.say(Msg.t(lang, "bulk.none", "There is no zero-cost request waiting for you.") + excluded); return; }
        List<String> zids = zero.stream().map(m -> String.valueOf(m.get("id"))).toList();
        o.actions.add(card("BULK_APPROVE", Msg.t(lang, "bulk.title", "Approve {0} zero-cost request(s)", zids.size()), map("requestIds", zids, "names", zero.stream().map(m -> m.get("id") + " " + m.get("employeeName")).toList())));
        o.say(Msg.t(lang, "bulk.ready", "{0} zero-cost request(s) can be approved together: {1}.", zids.size(), String.join(", ", zids)) + excluded + " " + Msg.t(lang, "confirm.below", "Confirm below."));
    }

    /** The waiting list: one row when the question points at it ("and the first one?"), else one card to decide several together. */
    private void queue(Understand.Parsed p, Map<String, ToolResult> results, Outcome o) {
        String lang = p.lang();
        List<Map<String, Object>> queue = items(results, "get_pending_approvals");
        List<String> ids = strings(p.args().get("requestIds"));
        if (p.args().containsKey("requestIds")) {
            queue.stream().filter(m -> ids.contains(String.valueOf(m.get("id")))).findFirst().ifPresent(m -> o.say(m.get("id") + ": " + m.get("courseTitle") + " (" + m.get("employeeName") + ", "
                    + eur(new BigDecimal(String.valueOf(m.get("costEur") == null ? 0 : m.get("costEur")))) + ")."));
            return;
        }
        if (queue.size() < 2) return;
        List<Map<String, Object>> rows = queue.stream().limit(25).map(m -> map("id", m.get("id"), "person", m.get("employeeName"), "title", m.get("courseTitle"), "costEur", m.get("costEur"), "zeroCost", Boolean.TRUE.equals(m.get("zeroCost")), "version", m.get("version"))).toList();
        o.actions.add(card("BULK_DECIDE", Msg.f(lang, "Approve or reject {0} request(s)", rows.size()), map("requestIds", rows.stream().map(r -> String.valueOf(r.get("id"))).toList(), "rows", rows)));
    }

    private void assign(Caller c, Understand.Parsed p, String question, UUID mention, Outcome o) {
        String lang = p.lang(); Snapshot s = data.get(); String topic = p.arg("topic") == null ? "" : p.arg("topic");
        List<UUID> team = new ArrayList<>(scope.activeVisible(c));
        List<UUID> named = mention != null ? List.of(mention) : team.stream().filter(id -> mentionsName(question, s.emp(id).name())).toList();
        for (UUID id : named) for (String w : CatalogueSearch.words(s.emp(id).name())) topic = (" " + topic + " ").replace(" " + w + " ", " ").strip();
        String subject = topic;
        List<Course> found = CatalogueSearch.rank(s.courses.values().stream().filter(Course::orderable).toList(), topic);
        if (found.isEmpty()) {
            var near = ExtraTools.closest(s, topic);
            o.say(Msg.t(lang, "assign.nocourse", "I could not find an active course for “{0}”. The closest ones: {1}. Which one should I assign?", topic, near.stream().map(k -> "“" + k.title() + "”").collect(Collectors.joining(", "))));
            near.forEach(k -> o.followUps.add(ask("Assign “" + k.title() + "” to my team")));
            return;
        }
        String asked = Lang.norm(question);
        Course exact = found.stream().filter(k -> asked.contains(Lang.norm(k.title())) || Lang.norm(subject).equals(Lang.norm(k.title()))).max(Comparator.comparingInt(k -> k.title().length())).orElse(null);
        Course course = exact != null ? exact : found.get(0);
        boolean mandatory = Lang.norm(question).matches(".*\\b(mandatory|obligatoire|obrigatorio|obrigatoria)\\b.*");
        LocalDate due = Understand.dateOf(Lang.norm(question), s.config.referenceDate());
        if (mandatory && due == null) { o.say(Msg.t(lang, "assign.date", "A mandatory assignment needs a target date. Ask again with a date, for example “assign {0} as mandatory by {1}”.", "“" + course.title() + "”", s.config.referenceDate().plusDays(30))); return; }
        String type = mandatory ? "MANDATORY" : "RECOMMENDED";
        List<UUID> targets = named.isEmpty() ? team : named;
        java.util.function.BiPredicate<UUID, Course> has = (id, k) -> s.activities.stream().anyMatch(x -> id.equals(x.employeeId()) && k.courseId().equals(x.courseId()) && x.completed())
                || jdbc.queryForObject("select count(*) from training_assignment where employee_id = ? and course_id = ? and type = ? and state = 'ACTIVE'", Integer.class, id, k.courseId(), type) > 0;
        if (exact == null && found.size() > 1) {   // only courses that someone still lacks are worth choosing
            List<Course> useful = found.stream().filter(k -> targets.stream().anyMatch(id -> !has.test(id, k))).toList();
            if (!useful.isEmpty()) { found = useful; course = useful.get(0); }
        }
        if (exact == null && found.size() > 1) {   // several courses fit the words: the person picks, the assistant does not
            List<Map<String, Object>> options = found.stream().limit(AssistantService.MAX_COURSE_CHOICES).map(k -> map("courseId", k.courseId(), "title", k.title(), "provider", k.provider(),
                    "costEur", k.cost() == null ? BigDecimal.ZERO : k.cost(), "durationHours", k.hours() == null ? BigDecimal.ZERO : k.hours().setScale(2, java.math.RoundingMode.HALF_UP))).toList();
            o.actions.add(card("CHOOSE_ASSIGNMENT", Msg.f(lang, "Choose the course to assign to {0} person(s)", targets.size()),
                    map("options", options, "type", type, "targetDate", mandatory ? due.toString() : null, "employeeIds", targets.stream().map(UUID::toString).toList(), "names", targets.stream().map(id -> s.emp(id).name()).toList())));
            o.say(Msg.f(lang, "{0} courses match “{1}”. Choose the one to assign below; nothing is assigned until you confirm.", found.size(), subject));
            return;
        }
        List<UUID> open = new ArrayList<>(); List<String> skipped = new ArrayList<>();
        for (UUID id : targets) {
            if (has.test(id, course)) skipped.add(s.emp(id).name()); else open.add(id);
        }
        String skip = skipped.isEmpty() ? "" : " " + Msg.t(lang, "assign.skipped", "{0} already have it or completed it: {1}.", skipped.size(), skipped.stream().limit(5).collect(Collectors.joining(", ")));
        if (open.isEmpty()) { o.say(Msg.t(lang, "assign.nobody", "Nobody is left to assign “{0}” to.", course.title()) + skip); return; }
        List<String> names = open.stream().map(id -> s.emp(id).name()).toList();
        o.actions.add(card("ASSIGN_COURSE", Msg.t(lang, "assign.title", "Assign “{0}” to {1} person(s)", course.title(), open.size()),
                map("courseId", course.courseId(), "title", course.title(), "type", type, "targetDate", mandatory ? due.toString() : null, "employeeIds", open.stream().map(UUID::toString).toList(), "names", names)));
        o.say(Msg.t(lang, "assign.ready", "I can assign “{0}” as {1} to {2} person(s).", course.title(), type.toLowerCase(Locale.ROOT), open.size()) + skip + " " + Msg.t(lang, "confirm.below", "Confirm below."));
    }

    static boolean mentionsName(String question, String name) {
        List<String> q = Lang.tokens(Lang.norm(question)), n = Lang.tokens(Lang.norm(name));
        if (n.isEmpty()) return false;
        // the first or last name, as a whole word of at least 3 letters
        for (String w : new String[]{n.get(0), n.get(n.size() - 1)}) if (w.length() >= 3 && q.contains(w)) return true;
        return false;
    }

    private void delegate(Caller c, String question, Outcome o) {
        String lang = Lang.detect(question);
        var managers = jdbc.queryForList("select distinct e.id, e.full_name as name from user_role ur join user_account ua on ua.id = ur.user_id join employee e on e.id = ua.employee_id where ur.role = 'MANAGER' and e.id <> ? order by e.full_name", c.employeeId());
        if (managers.isEmpty()) { o.say(Msg.t(lang, "delegate.nobody", "No other person holds the Manager role, so there is nobody to delegate to.")); return; }
        var named = managers.stream().filter(m -> mentionsName(question, String.valueOf(m.get("name")))).toList();
        LocalDate today = LocalDate.now(), until = Understand.dateOf(Lang.norm(question), today);
        if (named.size() != 1 || until == null) {
            String who = (named.size() > 1 ? named : managers).stream().limit(5).map(m -> String.valueOf(m.get("name"))).collect(Collectors.joining(", "));
            o.say(Msg.t(lang, "delegate.ask", "Tell me who and until when in one sentence, for example “delegate my approvals to {0} until {1}”. Managers you can choose: {2}.", managers.get(0).get("name"), today.plusDays(7), who));
            return;
        }
        var m = named.get(0);
        if (until.isBefore(today)) { o.say(Msg.t(lang, "delegate.past", "{0} is in the past. Give a date from today on.", until)); return; }
        Integer overlap = jdbc.queryForObject("select count(*) from delegation where delegator_employee_id = ? and revoked_at is null and from_date <= ? and to_date >= ?", Integer.class, c.employeeId(), until, today);
        if (overlap != null && overlap > 0) { o.say(Msg.t(lang, "delegate.overlap", "You already have a delegation in this period. Revoke it first on the Delegations screen.")); o.followUps.add(open("Open delegations", "/manager/delegations")); return; }
        o.actions.add(card("DELEGATE", Msg.t(lang, "delegate.title", "Delegate approvals to {0}", m.get("name")), map("delegateId", String.valueOf(m.get("id")), "name", m.get("name"), "from", today.toString(), "to", until.toString())));
        o.say(Msg.t(lang, "delegate.ready", "{0} would decide your approvals from {1} to {2}. Confirm below.", m.get("name"), today, until));
    }

    private void remindMe(Caller c, Understand.Parsed p, Outcome o) {
        String lang = p.lang(); Snapshot s = data.get(); LocalDate ref = s.config.referenceDate();
        int days = p.args().get("daysBefore") instanceof Integer i ? i : 7;
        var next = engine.compute(s).byEmployeeObl().getOrDefault(c.employeeId(), List.of()).stream().filter(x -> !"COMPLETED".equals(x.trainingStatus()) && x.deadline() != null && x.deadline().isAfter(ref)).min(Comparator.comparing(Obligation::deadline)).orElse(null);
        if (next == null) { o.say(Msg.t(lang, "remind.nodeadline", "You have no upcoming dated deadline to be reminded of.")); return; }
        List<LocalDate> set = jdbc.queryForList("select remind_on from personal_reminder where employee_id = ? and obligation_key = ? and delivered_at is null order by remind_on", java.sql.Date.class, c.employeeId(), next.key())
                .stream().map(java.sql.Date::toLocalDate).toList();
        LocalDate on = next.deadline().minusDays(days);
        if (!on.isAfter(ref)) {   // never pick another date silently
            List<LocalDate> choices = java.util.stream.Stream.of(ref.plusDays(1), next.deadline().minusDays(1), next.deadline()).filter(d -> d.isAfter(ref) && !d.isAfter(next.deadline()) && !set.contains(d)).distinct().limit(3).toList();
            if (choices.isEmpty()) { o.say(Msg.f(lang, "{0} days before “{1}” (due {2}) was {3}, which has passed, and there is no later date left to offer.", days, next.title(), next.deadline(), on)); return; }
            o.say(Msg.f(lang, "{0} days before “{1}” (due {2}) was {3}, which has passed. Choose another date below.", days, next.title(), next.deadline(), on)
                    + (set.isEmpty() ? "" : " " + Msg.f(lang, "You already have a reminder on {0}.", set.get(0))));
            for (LocalDate d : choices) o.actions.add(reminderCard(lang, next, d, !set.isEmpty()));
            return;
        }
        if (set.contains(on)) { o.say(Msg.t(lang, "remind.exists", "You already have a reminder for “{0}” on {1}.", next.title(), on)); return; }
        o.actions.add(reminderCard(lang, next, on, !set.isEmpty()));
        o.say(set.isEmpty() ? Msg.t(lang, "remind.ready", "“{0}” is due on {1}. I can remind you on {2}. Confirm below.", next.title(), next.deadline(), on)
                : Msg.f(lang, "You already have a reminder for “{0}” on {1}. I can move it to {2}. Confirm below.", next.title(), set.get(0), on));
    }

    private static Map<String, Object> reminderCard(String lang, Obligation next, LocalDate on, boolean move) {
        return card("SET_REMINDER", move ? Msg.f(lang, "Move my reminder to {0}", on) : Msg.t(lang, "remind.title", "Remind me on {0}", on),
                map("obligationKey", next.key(), "title", next.title(), "deadline", next.deadline().toString(), "remindOn", on.toString(), "replace", move));
    }

    @SuppressWarnings("unchecked")
    private void goal(Caller c, Understand.Parsed p, Map<String, ToolResult> results, Outcome o) {
        ToolResult t = results.get("plan_learning_goal");
        if (t == null || !(t.data() instanceof Map<?, ?> m) || !(m.get("courses") instanceof List<?> l) || l.isEmpty()) return;
        List<Map<String, Object>> courses = (List<Map<String, Object>>) l;
        o.actions.add(card("REQUEST_PLAN", Msg.t(p.lang(), "plan.title", "Enrol in or request all {0} courses", courses.size()),
                map("courseIds", courses.stream().map(k -> String.valueOf(k.get("id"))).toList(), "names", courses.stream().map(k -> String.valueOf(k.get("title"))).toList(), "totalCostEur", m.get("totalCostEur"), "topic", p.arg("topic"))));
    }

    @SuppressWarnings("unchecked")
    private void careerPlan(Understand.Parsed p, Map<String, ToolResult> results, Outcome o) {
        ToolResult t = results.get("plan_career_path");
        if (t == null || !(t.data() instanceof Map<?, ?> m) || m.get("target") == null || !(m.get("courses") instanceof List<?> l) || l.isEmpty()) {
            o.followUps.add(open("Open my career path", "/employee/career")); return;
        }
        Map<String, Object> plan = (Map<String, Object>) m;
        if (plan.get("startedPathId") != null && String.valueOf(plan.get("startedPathId")).equals(plan.get("pathId"))) {
            o.add(Msg.f(p.lang(), "You already started this path; it is in your learning paths.")); o.followUps.add(open("Open my learning paths", "/employee/paths")); return;
        }
        o.actions.add(CareerTools.startCareerCard(p.lang(), plan));
    }

    @SuppressWarnings("unchecked")
    private void onboardingCard(Caller c, Understand.Parsed p, Map<String, ToolResult> results, Outcome o) {
        ToolResult t = results.get("get_onboarding_status");
        if (t == null || !(t.data() instanceof Map<?, ?> m) || !(m.get("newcomers") instanceof List<?> l)) return;
        List<Map<String, Object>> open = ((List<Map<String, Object>>) l).stream().filter(r -> !Boolean.TRUE.equals(r.get("assigned"))).toList();
        if (open.isEmpty()) return;
        o.actions.add(card("ASSIGN_ONBOARDING", Msg.f(p.lang(), "Give {0} newcomer(s) their onboarding path", open.size()),
                map("employeeIds", open.stream().map(r -> String.valueOf(r.get("employeeId"))).toList(), "names", open.stream().map(r -> String.valueOf(r.get("name"))).toList(),
                        "byPath", m.get("toAssignByPath"), "expectedCount", open.size())));
    }

    @SuppressWarnings("unchecked")
    private void draftCard(Caller c, Understand.Parsed p, Map<String, ToolResult> results, Outcome o) {
        if (!c.is("TRAINING")) return;
        String skill = p.arg("skill");
        if (skill == null) {
            ToolResult g = results.get("get_skill_gaps");
            if (g != null && g.data() instanceof Map<?, ?> m && m.get("skillId") != null) skill = String.valueOf(m.get("skillId"));
            ToolResult w = results.get("get_workforce_summary");
            if (skill == null && w != null && w.data() instanceof Map<?, ?> m && m.get("skills") instanceof List<?> l)
                skill = ((List<Map<String, Object>>) l).stream().filter(k -> Boolean.TRUE.equals(k.get("noCourse"))).map(k -> String.valueOf(k.get("id"))).findFirst().orElse(null);
        }
        if (skill == null) return;
        Map<String, Object> pv = career.draftPreview(skill);
        if (((Number) pv.get("existing")).intValue() > 0) return;
        o.actions.add(card("DRAFT_COURSE", Msg.f(p.lang(), "Draft a course for {0}", pv.get("skill")), pv));
    }

    private void renewal(Caller c, String lang, Outcome o) {
        Snapshot s = data.get(); LocalDate ref = s.config.referenceDate();
        for (Cert k : s.certs.stream().filter(k -> k.employeeId().equals(c.employeeId()) && k.expires() != null && k.expires().isBefore(ref)).toList()) {
            if (s.certs.stream().anyMatch(n -> k.certId().equals(n.renews()))) continue;
            if (openRenewal(c, k.certId()) != null) continue;
            BigDecimal cost = jdbc.queryForObject("select coalesce(cost_eur, 0) from certification where cert_id = ?", BigDecimal.class, k.certId());
            o.actions.add(card("REQUEST_RENEWAL", Msg.f(lang, "Request renewal of “{0}”", k.name()), map("certificationId", k.certId(), "title", k.name(), "expired", k.expires().toString(), "costEur", cost)));
            if (o.actions.size() == 3) break;
        }
        if (!o.actions.isEmpty()) o.add(Msg.f(lang, "I can submit a renewal request for you; confirm below."));
    }

    private String openRenewal(Caller c, String certId) {
        var l = jdbc.queryForList("select request_id from training_request where employee_id = ? and certification_id = ? and state = 'PENDING' limit 1", String.class, c.employeeId(), certId);
        return l.isEmpty() ? null : l.get(0);
    }

    private static final Pattern QUOTED = Pattern.compile("[\"“«]\\s*([^\"”»]{3,120}?)\\s*[\"”»]");
    private static Matcher field(String q, String names) {
        Matcher m = Pattern.compile("\\b(?:" + names + ")\\s*[:=]?\\s+([^,;\"”]{2,60}?)(?=\\s*(?:,|;|\\.\\s|\\.$|$|\\bprovider\\b|\\bcategory\\b|https?://|\\d+(?:[.,]\\d+)?\\s*(?:h\\b|hours?|eur|€)))", Pattern.CASE_INSENSITIVE).matcher(q);
        return m;
    }
    private static String value(String q, String names) { Matcher m = field(q, names); return m.find() ? m.group(1).strip() : null; }

    private void createCourse(Understand.Parsed p, String question, Outcome o) {
        String lang = p.lang(); Matcher t = QUOTED.matcher(question);
        String name = t.find() ? t.group(1) : value(question, "title|called|named|titre|titulo|intitule");
        String provider = value(question, "provider|fournisseur|fornecedor"), category = value(question, "category|categorie|categoria");
        String hours = p.arg("hours"), cost = p.arg("cost"), url = p.arg("url") == null ? null : p.arg("url").replaceAll("[.,;]+$", "");
        List<String> missing = new ArrayList<>();
        if (name == null) missing.add("title (in quotes)"); if (provider == null) missing.add("provider"); if (category == null) missing.add("category");
        if (hours == null) missing.add("duration in hours"); if (cost == null) missing.add("cost in €"); if (url == null) missing.add("link");
        o.followUps.add(open("Open the catalogue", "/training/catalogue"));
        if (!missing.isEmpty()) {
            o.say(Msg.t(lang, "create.missing", "To add a course I still need: {0}. For example: add course \"Kubernetes Basics\", provider LinkedIn, category IT, 6 hours, 0 €, https://example.org/course.", String.join(", ", missing)));
            return;
        }
        String same = data.get().courses.values().stream().filter(k -> k.active() && Lang.norm(k.title()).equals(Lang.norm(name))).map(Course::courseId).findFirst().orElse(null);
        if (same != null) { o.say(Msg.t(lang, "create.exists", "An active course called “{0}” already exists ({1}).", name, same)); return; }
        o.actions.add(card("CREATE_COURSE", Msg.t(lang, "create.title", "Create course “{0}”", name), map("title", name, "provider", provider, "category", category, "durationHours", hours, "costEur", cost, "url", url)));
        o.say(Msg.t(lang, "create.ready", "Here is the course as I understood it. Check the fields and confirm below."));
    }

    private void report(Caller c, Understand.Parsed p, Map<String, ToolResult> results, Outcome o) {
        String body = results.values().stream().map(ToolResult::summary).collect(Collectors.joining(" "));
        if (body.isBlank()) return;
        o.actions.add(card("SEND_REPORT", Msg.t(p.lang(), "report.title", "Send me this compliance summary"), map("body", body)));
        if (Boolean.TRUE.equals(p.args().get("monthly"))) o.add(Msg.t(p.lang(), "report.once", "Monthly scheduling is not available yet; I can send it once now."));
    }

    private void remindBu(Caller c, Understand.Parsed p, Outcome o) {
        String bu = p.arg("bu"), lang = p.lang(); if (bu == null) return;   // company-wide reminders use the existing overdue card
        Snapshot s = data.get();
        Object raw = reminders.bulk(c, new ReminderController.BulkBody("PREVIEW", List.of())).get("recipients");
        @SuppressWarnings("unchecked") List<Map<String, Object>> all = (List<Map<String, Object>>) raw;
        List<Map<String, Object>> unit = all.stream().filter(m -> bu.equalsIgnoreCase(String.valueOf(m.get("bu")))).toList();
        List<Map<String, Object>> mine = unit.stream().filter(m -> !Boolean.TRUE.equals(m.get("alreadyToday"))).toList();
        if (mine.isEmpty() && !unit.isEmpty()) { o.say(Msg.f(lang, "{0} person(s) were just reminded, inside the reminder interval, so I am not offering to remind them again.", unit.size())); return; }
        if (mine.isEmpty()) { o.say(Msg.t(lang, "remindbu.none", "Nobody in {0} has overdue training.", bu)); return; }
        o.actions.add(card("REMIND_PEOPLE", Msg.f(lang, "Remind {0} person(s) in {1}", mine.size(), bu),
                map("employeeIds", mine.stream().map(m -> String.valueOf(m.get("employeeId"))).toList(), "names", mine.stream().map(m -> m.get("name")).toList())));
        o.say(Msg.t(lang, "remindbu.ready", "{0} person(s) in {1} have overdue training. Confirm below to remind them.", mine.size(), bu));
    }

    // ------------------------------------------------------------------ preview
    public Map<String, Object> preview(String kind, Map<String, Object> pl) {
        List<Map<String, Object>> lines = new ArrayList<>(); List<String> notesOut = new ArrayList<>(); String button = "Confirm"; boolean editable = false;
        switch (kind) {
            case "WITHDRAW_REQUEST" -> { line(lines, "Request", pl.get("requestId")); line(lines, "Course", pl.get("title")); button = "Withdraw request"; notesOut.add("A withdrawn request cannot be reopened; you can submit a new one."); }
            case "APPROVE_REQUEST", "REJECT_REQUEST" -> {
                line(lines, "Request", pl.get("requestId")); line(lines, "Person", pl.get("person")); line(lines, "Course", pl.get("title")); line(lines, "Cost", pl.get("costEur") + " €");
                if (kind.equals("REJECT_REQUEST")) { line(lines, "Reason", pl.get("comment")); button = "Reject"; notesOut.add("The person is told the reason. A rejection is final."); }
                else button = "Approve";
            }
            case "BULK_APPROVE" -> { line(lines, "Requests", String.join(", ", strings(pl.get("names")))); button = "Approve all"; notesOut.add("Only zero-cost requests are included."); }
            case "BULK_DECIDE" -> { button = "Approve selected"; notesOut.add("Only zero-cost requests can be approved together; decide paid ones one by one."); notesOut.add("The person is told the reason. A rejection is final."); }
            case "CHOOSE_ASSIGNMENT" -> { line(lines, "Type", String.valueOf(pl.get("type")).toLowerCase(Locale.ROOT)); if (pl.get("targetDate") != null) line(lines, "Due", pl.get("targetDate")); line(lines, "People", String.join(", ", strings(pl.get("names")))); button = "Assign"; }
            case "ASSIGN_COURSE" -> { line(lines, "Course", pl.get("title")); line(lines, "Type", String.valueOf(pl.get("type")).toLowerCase(Locale.ROOT)); if (pl.get("targetDate") != null) line(lines, "Due", pl.get("targetDate")); line(lines, "People", String.join(", ", strings(pl.get("names")))); button = "Assign"; }
            case "DELEGATE" -> { line(lines, "Delegate", pl.get("name")); line(lines, "From", pl.get("from")); line(lines, "To", pl.get("to")); button = "Delegate"; }
            case "SWITCH_ROLE" -> { line(lines, "New role", roleName(String.valueOf(pl.get("targetRole")))); button = "Switch role"; notesOut.add("A new conversation starts in the new role."); }
            case "SET_REMINDER" -> { line(lines, "Training", pl.get("title")); line(lines, "Due", pl.get("deadline")); line(lines, "Remind on", pl.get("remindOn")); button = "Set reminder"; }
            case "REQUEST_PLAN" -> { line(lines, "Courses", String.join(", ", strings(pl.get("names")))); line(lines, "Total cost", pl.get("totalCostEur") + " €"); button = "Confirm"; editable = true; notesOut.add("Free courses are enrolled straight away, with no approval."); notesOut.add("One request is submitted per paid course, each with its own approval."); }
            case "REQUEST_RENEWAL" -> { line(lines, "Certification", pl.get("title")); line(lines, "Expired on", pl.get("expired")); line(lines, "Cost", pl.get("costEur") + " €"); button = "Request renewal"; editable = true; }
            case "CREATE_COURSE" -> { for (String k : List.of("title", "provider", "category", "durationHours", "costEur", "url")) line(lines, switch (k) { case "durationHours" -> "Hours"; case "costEur" -> "Cost (€)"; case "url" -> "Link"; default -> Text.label(k); }, pl.get(k)); button = "Create course"; }
            case "START_CAREER_PATH" -> {
                line(lines, "Target", pl.get("targetTitle")); line(lines, "Courses", String.join(", ", strings(pl.get("names")))); button = "Start my path";
                notesOut.add("The plan is saved as a learning path with a 6-month target, and you are enrolled in its free courses."); notesOut.add("It prepares you for a review; it does not promote anyone.");
            }
            case "ASSIGN_ONBOARDING" -> {
                line(lines, "Newcomers", strings(pl.get("names")).size() > 8 ? String.join(", ", strings(pl.get("names")).subList(0, 8)) + "…" : String.join(", ", strings(pl.get("names"))));
                if (pl.get("byPath") instanceof Map<?, ?> bp) bp.forEach((k, v) -> line(lines, String.valueOf(k), v + " people"));
                button = "Assign onboarding"; notesOut.add("Each person is notified, with a target date 60 days after they started (at least two weeks from now).");
            }
            case "DRAFT_COURSE" -> {
                line(lines, "Skill", pl.get("skill")); line(lines, "Title", pl.get("title")); line(lines, "Outline", String.join(" · ", strings(pl.get("topics"))));
                line(lines, "Duration", pl.get("durationHours") + " h"); line(lines, "Needed by", String.join(", ", strings(pl.get("neededBy")))); button = "Save draft";
                notesOut.add("The draft is saved inactive: nobody sees it until you review and publish it from the Skills screen.");
            }
            case "SEND_REPORT" -> { line(lines, "Summary", pl.get("body")); button = "Send to me"; notesOut.add("Delivered to your notifications (and by e-mail if mail is configured)."); }
            default -> {}
        }
        notesOut.add("Nothing changes until you confirm.");
        Map<String, Object> out = map("lines", lines, "notes", notesOut, "button", button, "editable", editable);
        if ("BULK_DECIDE".equals(kind)) out.put("rows", pl.get("rows"));
        return out;
    }
    private static void line(List<Map<String, Object>> l, String label, Object v) { l.add(map("label", label, "value", v == null ? "—" : String.valueOf(v))); }

    // ------------------------------------------------------------------ stale cards
    /** Null while the card can still be confirmed; otherwise why it no longer can, with the screen that shows the current state. */
    public Map<String, Object> stale(Caller c, String kind, Map<String, Object> pl) {
        Snapshot s = data.get(); String base = "/" + c.role().toLowerCase(Locale.ROOT);
        switch (kind) {
            case "WITHDRAW_REQUEST" -> {
                Request r = s.requests.get(String.valueOf(pl.get("requestId")));
                if (r == null || !"PENDING".equals(r.state())) return note("No longer needed: " + pl.get("requestId") + " is " + (r == null ? "gone" : r.state().toLowerCase(Locale.ROOT)) + ".", base + "/requests/" + pl.get("requestId"));
            }
            case "APPROVE_REQUEST", "REJECT_REQUEST" -> {
                Request r = s.requests.get(String.valueOf(pl.get("requestId")));
                if (r == null || !"PENDING".equals(r.state()) || !c.role().equals(r.stage())) return note("Already done: " + pl.get("requestId") + " is no longer waiting for you.", base + "/approvals/" + pl.get("requestId"));
            }
            case "BULK_APPROVE", "BULK_DECIDE" -> {
                if (strings(pl.get("requestIds")).stream().noneMatch(id -> { Request r = s.requests.get(id); return r != null && "PENDING".equals(r.state()) && c.role().equals(r.stage()); }))
                    return note("Already done: none of these requests is waiting for you.", base + "/approvals");
            }
            case "REQUEST_COURSE" -> {
                String cid = String.valueOf(pl.get("courseId"));
                var r = s.requests.values().stream().filter(x -> x.employeeId().equals(c.employeeId()) && cid.equals(x.courseId()) && counts(x.state())).findFirst();
                if (r.isPresent()) return note("Already done: requested as " + r.get().requestId() + ".", base + "/requests/" + r.get().requestId());
                if (s.assignments.stream().anyMatch(a -> a.employeeId().equals(c.employeeId()) && cid.equals(a.courseId()) && "ACTIVE".equals(a.state()) && !"RECOMMENDED".equals(a.type())))
                    return note("Already done: you are enrolled in this course.", base + "/training");
            }
            case "REQUEST_PLAN" -> {
                boolean all = strings(pl.get("courseIds")).stream().allMatch(cid -> s.requests.values().stream().anyMatch(x -> x.employeeId().equals(c.employeeId()) && cid.equals(x.courseId()) && counts(x.state()))
                        || s.assignments.stream().anyMatch(a -> a.employeeId().equals(c.employeeId()) && cid.equals(a.courseId()) && "ACTIVE".equals(a.state()) && !"RECOMMENDED".equals(a.type())));
                if (all) return note("Already done: you are enrolled in or have requested every course in the plan.", base + "/requests");
            }
            case "REQUEST_RENEWAL" -> { String rid = openRenewal(c, String.valueOf(pl.get("certificationId"))); if (rid != null) return note("Already done: requested as " + rid + ".", base + "/requests/" + rid); }
            case "SET_REMINDER" -> {
                Integer n = jdbc.queryForObject("select count(*) from personal_reminder where employee_id = ? and obligation_key = ? and remind_on = ?", Integer.class, c.employeeId(), pl.get("obligationKey"), LocalDate.parse(String.valueOf(pl.get("remindOn"))));
                if (n != null && n > 0) return note("Already done: this reminder is set.", base + "/dashboard");
            }
            case "DELEGATE" -> {
                Integer n = jdbc.queryForObject("select count(*) from delegation where delegator_employee_id = ? and revoked_at is null and from_date <= ? and to_date >= ?", Integer.class, c.employeeId(), LocalDate.parse(String.valueOf(pl.get("to"))), LocalDate.parse(String.valueOf(pl.get("from"))));
                if (n != null && n > 0) return note("No longer needed: a delegation already covers this period.", "/manager/delegations");
            }
            case "ASSIGN_COURSE" -> {
                boolean all = strings(pl.get("employeeIds")).stream().allMatch(id -> jdbc.queryForObject("select count(*) from training_assignment where employee_id = ? and course_id = ? and type = ? and state = 'ACTIVE'", Integer.class, UUID.fromString(id), pl.get("courseId"), pl.get("type")) > 0);
                if (all) return note("Already done: everyone listed has this course.", base + "/heatmap");
            }
            case "CREATE_COURSE" -> {
                if (s.courses.values().stream().anyMatch(k -> k.active() && Lang.norm(k.title()).equals(Lang.norm(String.valueOf(pl.get("title")))))) return note("Already done: a course with this title exists.", "/training/catalogue");
            }
            case "START_CAREER_PATH" -> {
                String pid = s.pathAssignments.stream().filter(a -> a.employeeId().equals(c.employeeId()) && a.pathId().endsWith("-" + pl.get("target")) && a.pathId().startsWith("CAREER-")).map(PathAssign::pathId).findFirst().orElse(null);
                if (pid != null) return note("Already done: this path is in your learning paths.", base + "/paths");
            }
            case "ASSIGN_ONBOARDING" -> {
                Set<String> done = s.pathAssignments.stream().filter(a -> a.pathId().startsWith("ONB-")).map(a -> a.employeeId().toString()).collect(Collectors.toSet());
                if (done.containsAll(strings(pl.get("employeeIds")))) return note("Already done: everyone listed has an onboarding path.", base + "/onboarding");
            }
            case "DRAFT_COURSE" -> {
                if (((Number) career.draftPreview(String.valueOf(pl.get("skillId"))).get("existing")).intValue() > 0) return note("No longer needed: a course now covers this skill.", "/training/skills");
                Integer drafted = jdbc.queryForObject("select count(*) from skill_course_link l join course c on c.course_id = l.course_id where l.skill_id = ? and l.source = 'AI_DRAFT' and c.origin = 'AI_DRAFT'", Integer.class, pl.get("skillId"));
                if (drafted != null && drafted > 0) return note("Already done: a draft for this skill is waiting for review.", "/training/skills");
            }
            default -> {}
        }
        return null;
    }
    private static Map<String, Object> note(String text, String route) { return map("note", text, "route", route); }

    // ------------------------------------------------------------------ execute (only after Confirm)
    public Map<String, Object> execute(Caller c, String actionId, String kind, Map<String, Object> pl, String text) {
        Map<String, Object> out = new LinkedHashMap<>(); String base = "/" + c.role().toLowerCase(Locale.ROOT);
        switch (kind) {
            case "WITHDRAW_REQUEST" -> { String id = String.valueOf(pl.get("requestId")); workflow.withdraw(c, id); out.put("requestId", id); out.put("route", "/employee/requests/" + id); }
            case "APPROVE_REQUEST", "REJECT_REQUEST" -> {
                String id = String.valueOf(pl.get("requestId"));
                String comment = kind.equals("REJECT_REQUEST") ? String.valueOf(pl.get("comment")) : null;
                var r = workflow.decide(c, "assistant-" + actionId, new WorkflowController.DecisionBody(id, kind.equals("APPROVE_REQUEST") ? "APPROVED" : "REJECTED", ((Number) pl.get("version")).intValue(), comment));
                out.put("requestId", id); out.put("state", r.get("state")); out.put("nextStage", r.get("currentStage")); out.put("route", base + "/approvals/" + id);
            }
            case "BULK_APPROVE" -> {
                var r = workflow.bulkApprove(c, new WorkflowController.BulkDecision(strings(pl.get("requestIds"))));
                out.put("approved", r.get("approved")); out.put("failed", r.get("failed")); out.put("route", base + "/approvals");
            }
            case "BULK_DECIDE" -> {
                List<String> selected = strings(pl.get("selected")); out.put("route", base + "/approvals");
                if ("APPROVED".equals(pl.get("decision"))) {
                    var r = workflow.bulkApprove(c, new WorkflowController.BulkDecision(selected));
                    out.put("approved", r.get("approved")); out.put("failed", r.get("failed"));
                    break;
                }
                @SuppressWarnings("unchecked") List<Map<String, Object>> rows = (List<Map<String, Object>>) pl.get("rows");
                int rejected = 0; ApiException last = null;
                for (var row : rows) {
                    String id = String.valueOf(row.get("id"));
                    if (!selected.contains(id)) continue;
                    try { workflow.decide(c, "assistant-" + actionId + "-" + id, new WorkflowController.DecisionBody(id, "REJECTED", ((Number) row.get("version")).intValue(), text)); rejected++; }
                    catch (ApiException e) { last = e; }   // one stale row must not hide what did happen to the others
                }
                if (rejected == 0 && last != null) throw last;
                out.put("rejected", rejected); out.put("failed", selected.size() - rejected);
            }
            case "ASSIGN_COURSE", "CHOOSE_ASSIGNMENT" -> {
                String due = pl.get("targetDate") == null ? null : String.valueOf(pl.get("targetDate"));
                var r = learning.assign(c, "assistant-" + actionId, new LearningController.AssignBody(String.valueOf(pl.get("courseId")), String.valueOf(pl.get("type")), due == null ? null : LocalDate.parse(due), strings(pl.get("employeeIds")), null));
                out.put("created", r.get("created")); out.put("route", base + "/heatmap");
            }
            case "DELEGATE" -> { delegations.create(c, new DelegationController.Body(String.valueOf(pl.get("delegateId")), LocalDate.parse(String.valueOf(pl.get("from"))), LocalDate.parse(String.valueOf(pl.get("to"))))); out.put("route", "/manager/delegations"); }
            case "SWITCH_ROLE" -> {
                String target = String.valueOf(pl.get("targetRole"));
                if (!rolesOf(c).contains(target)) throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_NOT_ALLOWED", "Role not allowed for this user");
                out.put("switchTo", target);   // the browser then calls the ordinary /auth/switch endpoint
            }
            case "SET_REMINDER" -> {
                // one pending reminder per obligation: a new date replaces the old one
                jdbc.update("delete from personal_reminder where employee_id = ? and obligation_key = ? and delivered_at is null", c.employeeId(), pl.get("obligationKey"));
                jdbc.update("insert into personal_reminder(id, employee_id, obligation_key, title, deadline, remind_on) values (?,?,?,?,?,?) on conflict do nothing", UUID.randomUUID(), c.employeeId(), pl.get("obligationKey"), pl.get("title"),
                        LocalDate.parse(String.valueOf(pl.get("deadline"))), LocalDate.parse(String.valueOf(pl.get("remindOn"))));
                audit.record(c, "PERSONAL_REMINDER_SET", "reminder", String.valueOf(pl.get("obligationKey")), null, Map.of("remindOn", pl.get("remindOn")));
                out.put("remindOn", pl.get("remindOn"));
            }
            case "REQUEST_PLAN" -> {
                c.require("EMPLOYEE");
                List<String> done = new ArrayList<>(), failed = new ArrayList<>(), enrolledIn = new ArrayList<>();
                for (String cid : strings(pl.get("courseIds"))) {
                    Snapshot s = data.get(); Course course = s.courses.get(cid);
                    if (course == null || !course.orderable() || s.requests.values().stream().anyMatch(x -> x.employeeId().equals(c.employeeId()) && cid.equals(x.courseId()) && counts(x.state()))) { failed.add(course == null ? cid : course.title()); continue; }
                    if (LearningController.isFree(course)) {
                        boolean already = s.assignments.stream().anyMatch(a -> a.employeeId().equals(c.employeeId()) && cid.equals(a.courseId()) && "ACTIVE".equals(a.state()) && !"RECOMMENDED".equals(a.type()));
                        if (already) failed.add(course.title()); else { learning.enrolFree(c, cid); enrolledIn.add(course.title()); }
                        continue;
                    }
                    String just = text != null && !text.isBlank() ? text.strip() : "Part of my learning goal: " + pl.get("topic") + ".";
                    var r = workflow.create(c, "assistant-" + actionId + "-" + cid, new WorkflowController.TrainingRequestBody(cid, null, course.cost() == null ? BigDecimal.ZERO : course.cost(), course.hours() == null ? BigDecimal.ZERO : course.hours(), just, null));
                    done.add(String.valueOf(r.get("id")));
                }
                if (done.isEmpty() && enrolledIn.isEmpty()) throw ApiException.conflict("NOTHING_TO_REQUEST", "None of these courses can be requested any more");
                out.put("requestIds", done); out.put("enrolledIn", enrolledIn); out.put("skipped", failed); out.put("route", done.isEmpty() ? "/employee/training" : "/employee/requests");
            }
            case "REQUEST_RENEWAL" -> {
                c.require("EMPLOYEE");
                String just = text != null && !text.isBlank() ? text.strip() : "Renewal of “" + pl.get("title") + "”, expired on " + pl.get("expired") + ".";
                var r = workflow.create(c, "assistant-" + actionId, new WorkflowController.TrainingRequestBody(null, String.valueOf(pl.get("certificationId")), new BigDecimal(String.valueOf(pl.get("costEur"))), BigDecimal.ZERO, just, null));
                out.put("requestId", r.get("id")); out.put("route", "/employee/requests/" + r.get("id"));
            }
            case "CREATE_COURSE" -> {
                var r = catalogue.create(c, new CatalogueController.CourseBody(String.valueOf(pl.get("provider")), String.valueOf(pl.get("title")), null, String.valueOf(pl.get("category")), new BigDecimal(String.valueOf(pl.get("durationHours"))), new BigDecimal(String.valueOf(pl.get("costEur"))), String.valueOf(pl.get("url")), null));
                out.put("courseId", r.get("id")); out.put("route", "/training/catalogue");
            }
            case "START_CAREER_PATH" -> out.putAll(career.start(c, (String) pl.get("current"), String.valueOf(pl.get("target"))));
            case "ASSIGN_ONBOARDING" -> out.putAll(career.assignOnboarding(c, strings(pl.get("employeeIds"))));
            case "DRAFT_COURSE" -> {
                var r = career.draftFor(c, String.valueOf(pl.get("skillId")), false);
                @SuppressWarnings("unchecked") Map<String, Object> d = (Map<String, Object>) r.get("draft");
                if (d == null) throw ApiException.conflict("COURSE_EXISTS", "A catalogue course already covers this skill");
                out.put("draftId", d.get("id")); out.put("title", d.get("title")); out.put("route", "/training/skills");
            }
            case "SEND_REPORT" -> {
                c.require("TRAINING");
                var sent = delivery.deliver(c, c.employeeId(), "COMPLIANCE_SUMMARY", null, "Compliance summary as of " + data.get().config.referenceDate(), String.valueOf(pl.get("body")), true, "report", null, "REPORT:" + actionId);
                audit.record(c, "REPORT_SENT", "report", actionId, null, Map.of("channels", sent)); out.put("channels", sent);
            }
            default -> throw ApiException.invalid("UNKNOWN_ACTION", "Unknown action");
        }
        return out;
    }

    /** Delivers personal reminders whose date has arrived. The date is compared with the reference date, like every deadline. */
    public int deliverPersonalReminders() {
        LocalDate ref = data.get().config.referenceDate(); int n = 0;
        for (var r : jdbc.queryForList("select id, employee_id, obligation_key, title, deadline from personal_reminder where delivered_at is null and remind_on <= ?", ref)) {
            UUID id = (UUID) r.get("id"), emp = (UUID) r.get("employee_id");
            if (jdbc.update("update personal_reminder set delivered_at = now() where id = ? and delivered_at is null", id) == 0) continue;
            delivery.deliver(null, emp, "PERSONAL", String.valueOf(r.get("obligation_key")), "Reminder: " + r.get("title"), "Due on " + r.get("deadline"), false, "reminder", null, "PERSONAL:" + id);
            n++;
        }
        return n;
    }
}
