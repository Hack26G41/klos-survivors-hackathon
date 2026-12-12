package com.klx.learninghub.ai;

import com.klx.learninghub.ai.ToolGateway.Ctx;
import com.klx.learninghub.ai.ToolGateway.ToolResult;
import com.klx.learninghub.api.BudgetController;
import com.klx.learninghub.api.Views;
import com.klx.learninghub.api.WorkflowController;
import com.klx.learninghub.common.ApiException;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Role-scoped read tools added for the assistant skills (requests, approvals, recommendations, budget, rankings, audit...).
 * Same rules as ToolGateway: read-only, scope from the verified caller, every figure from the same engines the screens use.
 * Presentation hints travel in the "_present" key of the tool data (blocks, sources, follow-ups) and never reach the model.
 */
@Component
public class ExtraTools {
    private final DataService data; private final ComplianceEngine engine; private final KpiService kpis; private final JdbcTemplate jdbc;
    private final WorkflowController workflow; private final BudgetController budget; private final TrendService trends;

    public ExtraTools(DataService data, ComplianceEngine engine, KpiService kpis, JdbcTemplate jdbc, WorkflowController workflow, BudgetController budget, TrendService trends) {
        this.data = data; this.engine = engine; this.kpis = kpis; this.jdbc = jdbc; this.workflow = workflow; this.budget = budget; this.trends = trends;
    }

    // ------------------------------------------------------------------ small helpers
    private static String lang(Ctx x) { String l = x.str("lang"); return l == null ? "en" : l; }
    private static Locale locale(String lang) { return "fr".equals(lang) ? Locale.FRENCH : "pt".equals(lang) ? Locale.forLanguageTag("pt-PT") : Locale.ENGLISH; }
    private static String base(Ctx x) { return "/" + x.c().role().toLowerCase(Locale.ROOT); }
    private static Map<String, Object> map(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }
    private static Map<String, Object> col(String key, String label, String kind) { return Map.of("key", key, "label", label, "kind", kind); }
    private static Map<String, Object> link(Object text, String route) { return map("text", text, "route", route); }
    private static Map<String, Object> table(String title, List<Map<String, Object>> cols, List<Map<String, Object>> rows, int total, String route, String label) {
        Map<String, Object> t = map("type", "table", "title", title, "columns", cols, "rows", rows.size() > AssistantBlocks.MAX_ROWS ? new ArrayList<>(rows.subList(0, AssistantBlocks.MAX_ROWS)) : rows, "total", total);
        if (route != null) t.put("link", Map.of("route", route, "label", label));
        return t;
    }
    private static Map<String, Object> tile(String label, Object value, String tone) { Map<String, Object> t = map("label", label, "value", value); if (tone != null) t.put("tone", tone); return t; }
    private static Map<String, Object> stats(List<Map<String, Object>> tiles) { return map("type", "stats", "tiles", tiles); }
    private static Map<String, Object> src(String label, String route) { return Map.of("label", label, "route", route); }
    private static Map<String, Object> ask(String q) { return Map.of("kind", "ask", "label", q); }
    private static Map<String, Object> open(String label, String route) { return Map.of("kind", "open", "label", label, "route", route); }
    private static Map<String, Object> present(List<Map<String, Object>> blocks, List<Map<String, Object>> sources, List<Map<String, Object>> follow) { return map("blocks", blocks, "sources", sources, "followUps", follow); }
    private static List<String> split(String s) { return s == null || s.isBlank() ? List.of() : Arrays.stream(s.split("[,;\\s]+")).filter(t -> !t.isBlank()).toList(); }
    private static ToolResult ok(Ctx x, Object d, String summary, List<String> ev) { return ToolGateway.ok(x, d, summary, ev); }
    private static BigDecimal bd(Object o) { return o == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(o)); }
    private static String eur(BigDecimal v) { return v == null ? "0" : v.setScale(v.scale() > 0 && v.remainder(BigDecimal.ONE).signum() != 0 ? 2 : 0, RoundingMode.HALF_UP).toPlainString(); }
    private static String h1(BigDecimal v) { return v == null ? "0" : v.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString(); }

    static String stageLabel(String stage, String lang) { return stage == null ? "" : Msg.t(lang, "stage." + stage, switch (stage) { case "MANAGER" -> "your manager"; case "TRAINING" -> "the Training team"; case "FINANCE" -> "Finance"; default -> stage; }); }
    static String approvalPath(boolean paid, String lang) { return paid ? Msg.t(lang, "path.paid", "paid: manager, Training, then Finance") : Msg.t(lang, "path.free", "free: no approval, you enrol directly"); }

    private static String courseTitle(Snapshot s, Request r) {
        if (r.courseId() != null && s.courses.containsKey(r.courseId())) return s.courses.get(r.courseId()).title();
        if (r.certificationId() != null) return s.certs.stream().filter(c -> r.certificationId().equals(c.certId())).map(Cert::name).findFirst().orElse(r.certificationId());
        return "—";
    }

    private static boolean titleMatches(String title, String query) {
        List<String> ws = CatalogueSearch.words(query); if (ws.isEmpty()) return true;
        String t = CatalogueSearch.fold(title);
        for (String w : ws) if (!t.contains(w)) return false;
        return true;
    }

    /** The three courses closest to a topic that matched nothing (fuzzy on title words), or the most completed ones. */
    static List<Course> closest(Snapshot s, String topic) {
        List<String> ws = CatalogueSearch.words(topic);
        record Sc(Course c, int d) {}
        List<Sc> scored = new ArrayList<>();
        for (Course c : s.courses.values()) {
            if (!c.orderable()) continue;
            int best = 99;
            for (String tw : CatalogueSearch.words(c.title() + " " + c.category())) for (String w : ws) { if (w.length() < 3) continue; best = Math.min(best, lev(tw, w)); }
            scored.add(new Sc(c, best));
        }
        List<Course> out = scored.stream().filter(x -> x.d() <= 3).sorted(Comparator.comparingInt(Sc::d).thenComparing(x -> x.c().title())).limit(3).map(Sc::c).collect(Collectors.toCollection(ArrayList::new));
        if (out.size() < 3) {
            Map<String, Long> pop = s.activities.stream().filter(a -> a.completed() && a.courseId() != null).collect(Collectors.groupingBy(Activity::courseId, Collectors.counting()));
            pop.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).map(e -> s.courses.get(e.getKey())).filter(c -> c != null && c.orderable() && !out.contains(c)).limit(3 - out.size()).forEach(out::add);
        }
        return out;
    }
    private static int lev(String a, String b) {
        int[] p = new int[b.length() + 1], q = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) { q[0] = i; for (int j = 1; j <= b.length(); j++) q[j] = Math.min(Math.min(q[j - 1] + 1, p[j] + 1), p[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1)); int[] t = p; p = q; q = t; }
        return p[b.length()];
    }

    private Map<String, Object> reqRow(Request r, Snapshot s, String lang, String base) {
        long w = WorkflowController.waitingDays(r, s); int sla = workflow.slaDays();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.requestId()); m.put("courseTitle", courseTitle(s, r)); m.put("state", r.state()); m.put("stage", r.stage()); m.put("nextApprover", "PENDING".equals(r.state()) ? stageLabel(r.stage(), lang) : null);
        m.put("waitingDays", w); m.put("slaDays", sla); m.put("escalated", "PENDING".equals(r.state()) && w >= sla);
        m.put("costEur", r.cost()); m.put("paid", r.paid()); m.put("requestDate", r.date()); m.put("version", r.version());
        Emp e = s.emp(r.employeeId()); m.put("employeeName", e == null ? null : e.name()); m.put("employeeId", r.employeeId());
        m.put("route", base + (base.equals("/employee") ? "/requests/" : "/approvals/") + r.requestId());
        List<Map<String, Object>> ds = new ArrayList<>(); for (Decision d : r.decisions()) ds.add(map("role", d.role(), "decision", d.decision(), "date", String.valueOf(d.date())));
        m.put("decisions", ds);
        return m;
    }

    private static String decisionsText(Request r) {
        if (r.decisions().isEmpty()) return "";
        return r.decisions().stream().map(d -> d.role() + " " + d.decision().toLowerCase(Locale.ROOT) + " " + d.date()).collect(Collectors.joining(", "));
    }

    // ------------------------------------------------------------------ registration
    void register(ToolGateway g) {
        // ===================================================== EMPLOYEE
        g.add("get_my_requests", "Own training requests with stage, waiting days and SLA.", List.of("EMPLOYEE"), x -> {
            Snapshot s = x.s(); String L = lang(x); String b = base(x);
            List<Request> mine = s.requests.values().stream().filter(r -> r.employeeId().equals(x.c().employeeId()))
                    .sorted(Comparator.comparing((Request r) -> String.valueOf(r.date())).reversed().thenComparing(Request::requestId, Comparator.reverseOrder())).toList();
            List<String> ids = split(x.str("requestId")); String q = x.str("query");
            List<Request> sel = !ids.isEmpty() ? mine.stream().filter(r -> ids.contains(r.requestId())).toList() : q != null && !q.isBlank() ? mine.stream().filter(r -> titleMatches(courseTitle(s, r), q)).toList() : mine;
            List<Map<String, Object>> rows = sel.stream().map(r -> reqRow(r, s, L, b)).toList();
            List<String> ev = sel.stream().map(r -> "request:" + r.requestId()).toList();
            boolean filtered = !ids.isEmpty() || (q != null && !q.isBlank());
            long pending = sel.stream().filter(r -> "PENDING".equals(r.state())).count(), approved = sel.stream().filter(r -> "APPROVED".equals(r.state())).count(), rejected = sel.stream().filter(r -> "REJECTED".equals(r.state())).count();
            String summary;
            if (mine.isEmpty()) summary = Msg.t(L, "req.none", "You have no training requests yet.");
            else if (filtered && sel.isEmpty()) summary = Msg.t(L, "req.notfound", "I cannot find {0} among your requests.", !ids.isEmpty() ? String.join(", ", ids) : "“" + q + "”");
            else if (sel.size() == 1 && filtered) {
                Request r = sel.get(0); String t = courseTitle(s, r);
                summary = switch (r.state()) {
                    case "PENDING" -> Msg.t(L, "req.one.pending", "{0} “{1}” is pending at the {2} stage, waiting {3} days (SLA {4} days).", r.requestId(), t, stageLabel(r.stage(), L), WorkflowController.waitingDays(r, s), workflow.slaDays())
                            + (r.decisions().isEmpty() ? "" : " " + decisionsText(r) + ".");
                    case "APPROVED" -> Msg.t(L, "req.one.approved", "{0} “{1}” is approved ({2}).", r.requestId(), t, decisionsText(r));
                    default -> Msg.t(L, "req.one.rejected", "{0} “{1}” was rejected ({2}).", r.requestId(), t, decisionsText(r));
                };
            } else if (pending == 0 && !filtered) summary = Msg.t(L, "req.nothing_waiting", "Nothing is waiting: all your requests are decided.") + " " + Msg.t(L, "req.total", "You have {0} in total ({1}).", Msg.count(L, sel.size(), "request", "request", "requests"), Msg.t(L, "req.counts", "{0} approved, {1} rejected", approved, rejected));
            else {
                String list = sel.stream().filter(r -> "PENDING".equals(r.state())).limit(5).map(r -> r.requestId() + " “" + courseTitle(s, r) + "” (" + stageLabel(r.stage(), L) + ", " + WorkflowController.waitingDays(r, s) + " d)").collect(Collectors.joining("; "));
                summary = Msg.t(L, "req.waiting", "You have {0} waiting: {1}.", Msg.count(L, pending, "request", "request", "requests"), list) + " " + Msg.t(L, "req.total", "You have {0} in total ({1}).", Msg.count(L, sel.size(), "request", "request", "requests"), Msg.t(L, "req.counts", "{0} approved, {1} rejected", approved, rejected));
            }
            List<Map<String, Object>> tr = new ArrayList<>();
            for (var r : rows) tr.add(map("id", link(r.get("id"), (String) r.get("route")), "course", r.get("courseTitle"), "state", r.get("state"), "stage", r.get("nextApprover"), "waiting", "PENDING".equals(r.get("state")) ? r.get("waitingDays") + " / " + r.get("slaDays") : null));
            List<Map<String, Object>> blocks = new ArrayList<>();
            if (!tr.isEmpty()) blocks.add(table("Your requests", List.of(col("id", "Request", "link"), col("course", "Course", "text"), col("state", "Status", "status"), col("stage", "Waiting for", "text"), col("waiting", "Waiting / SLA (days)", "text")), tr, rows.size(), b + "/requests", "Open My requests"));
            Map<String, Object> d = map("items", rows, "pending", pending, "approved", approved, "rejected", rejected, "filtered", filtered);
            d.put("_present", present(blocks, List.of(src("My requests", b + "/requests")), List.of(ask("Which mandatory trainings am I missing?"), open("Open My requests", b + "/requests"))));
            return ok(x, d, summary, ev);
        });

        g.add("get_my_recommendations", "Own recommendations from the recommendation engine, with real fallbacks.", List.of("EMPLOYEE"), x -> {
            Snapshot s = x.s(); String L = lang(x); String b = base(x); UUID me = x.c().employeeId(); Emp emp = s.emp(me);
            var rec = s.assignments.stream().filter(a -> a.employeeId().equals(me) && a.type().equals("RECOMMENDED") && a.state().equals("ACTIVE")).limit(x.limit()).toList();
            List<Map<String, Object>> recs = new ArrayList<>(); List<String> ev = new ArrayList<>();
            for (var a : rec) { Course c = s.courses.get(a.courseId()); recs.add(map("id", a.id(), "courseId", a.courseId(), "title", c == null ? a.courseId() : c.title(), "hours", c == null ? null : c.hours(), "costEur", c == null ? null : c.cost())); ev.add("assignment:" + a.id()); }
            Map<String, Object> d = map("recommended", recs, "mandatory", List.of(), "popular", List.of());
            List<Map<String, Object>> blocks = new ArrayList<>(); String summary;
            if (!recs.isEmpty()) {
                summary = Msg.t(L, "rec.some", "You have {0} open recommendation(s): {1}.", recs.size(), recs.stream().map(r -> "“" + r.get("title") + "”").collect(Collectors.joining(", ")));
                blocks.add(map("type", "chips", "title", "Recommended for you", "items", recs.stream().map(r -> r.get("title")).toList()));
            } else {
                var mand = x.cr().byEmployeeObl().getOrDefault(me, List.of()).stream().filter(o -> o.kind().equals("TRAINING") && !o.compliance().equals(ComplianceEngine.COMPLIANT) && !"COMPLETED".equals(o.trainingStatus())).sorted(Comparator.comparing((Obligation o) -> o.deadline() == null ? LocalDate.MAX : o.deadline())).limit(3).toList();
                Set<String> done = s.activities.stream().filter(a -> me.equals(a.employeeId()) && a.completed() && a.courseId() != null).map(Activity::courseId).collect(Collectors.toSet());
                Set<String> asked = s.requests.values().stream().filter(r -> r.employeeId().equals(me) && Actions.counts(r.state()) && r.courseId() != null).map(Request::courseId).collect(Collectors.toSet());
                Set<UUID> peers = emp == null || emp.bu() == null ? Set.of() : s.employees.values().stream().filter(e -> emp.bu().equals(e.bu()) && !e.id().equals(me)).map(Emp::id).collect(Collectors.toSet());
                Map<String, Long> pop = s.activities.stream().filter(a -> a.completed() && a.courseId() != null && peers.contains(a.employeeId())).collect(Collectors.groupingBy(Activity::courseId, Collectors.counting()));
                var popular = pop.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).map(e -> s.courses.get(e.getKey())).filter(c -> c != null && c.orderable() && !done.contains(c.courseId()) && !asked.contains(c.courseId())).limit(3).toList();
                d.put("mandatory", mand.stream().map(o -> Views.obligation(o, s)).toList()); d.put("popular", popular.stream().map(Views::course).toList());
                List<String> parts = new ArrayList<>(List.of(Msg.t(L, "rec.none", "There are no recommendations for you right now.")));
                if (!mand.isEmpty()) parts.add(Msg.t(L, "rec.fallback.mandatory", "Your mandatory items due soonest: {0}.", mand.stream().map(o -> "“" + o.title() + "” (" + o.deadline() + ")").collect(Collectors.joining(", "))));
                if (!popular.isEmpty()) parts.add(Msg.t(L, "rec.fallback.popular", "Popular in your business unit: {0}.", popular.stream().map(c -> "“" + c.title() + "”").collect(Collectors.joining(", "))));
                summary = String.join(" ", parts);
                if (!mand.isEmpty()) blocks.add(table("Due soonest", List.of(col("title", "Training", "text"), col("deadline", "Due", "date"), col("status", "Status", "status")), mand.stream().map(o -> map("title", o.title(), "deadline", o.deadline(), "status", o.compliance())).toList(), mand.size(), b + "/training", "Open My training"));
                if (!popular.isEmpty()) blocks.add(map("type", "chips", "title", "Popular in your business unit", "items", popular.stream().map(Course::title).toList()));
                ev.add("employee:" + me);
            }
            d.put("_present", present(blocks, List.of(src("Recommendations", b + "/recommendations")), List.of(open("Open recommendations", b + "/recommendations"), ask("What is my next deadline?"))));
            return ok(x, d, summary, ev);
        });

        g.add("get_my_certifications", "Own certification records with expiry.", List.of("EMPLOYEE"), x -> {
            Snapshot s = x.s(); String L = lang(x); String b = base(x);
            var l = s.certs.stream().filter(k -> k.employeeId().equals(x.c().employeeId())).limit(x.limit()).map(k -> Views.cert(k, s)).toList();
            var expired = l.stream().filter(c -> Boolean.TRUE.equals(c.get("expired"))).toList();
            String summary = l.isEmpty() ? Msg.f(L, "You have no certification records.") : expired.isEmpty() ? Msg.t(L, "cert.ok", "You have {0} valid certification(s).", l.size())
                    : Msg.t(L, "cert.expiredsummary", "You have {0} certification record(s); expired: {1}.", l.size(), expired.stream().map(c -> Msg.t(L, "cert.expired", "“{0}” expired on {1}", c.get("name"), c.get("expirationDate"))).collect(Collectors.joining("; ")));
            Map<String, Object> d = map("items", l, "expired", expired);
            List<Map<String, Object>> rows = new ArrayList<>(); for (var c : l) rows.add(map("name", c.get("name"), "expires", c.get("expirationDate"), "status", c.get("validity")));
            List<Map<String, Object>> blocks = new ArrayList<>();
            if (!rows.isEmpty()) blocks.add(table("Certifications", List.of(col("name", "Certification", "text"), col("expires", "Expires", "date"), col("status", "Validity", "status")), rows, rows.size(), b + "/certifications", "Open certifications"));
            d.put("_present", present(blocks, List.of(src("Certifications", b + "/certifications")), List.of(ask("What is my next deadline?"))));
            return ok(x, d, summary, l.stream().map(m -> "certification:" + m.get("id")).toList());
        });

        g.add("explain_compliance_rules", "The compliance rules that apply, with the caller's own reasons.", List.of("EMPLOYEE", "MANAGER", "TRAINING"), x -> {
            Config c = x.s().config; String L = lang(x);
            String rules = Msg.f(L, "A mandatory training is non-compliant when its deadline has passed and it is not completed. It is at risk when the deadline is within {0} days (courses up to {1} hours) or {2} days (longer courses); certifications warn {3} days before expiry. Compliance is calculated as of {4}.", c.warnShort(), c.shortHours().stripTrailingZeros().toPlainString(), c.warnLong(), c.warnCert(), c.referenceDate());
            List<String> ev = new ArrayList<>(List.of("configuration:" + c.revision()));
            Map<String, Object> d = map("rules", rules, "referenceDate", c.referenceDate().toString());
            String summary = rules;
            if (x.c().role().equals("EMPLOYEE")) {
                var open = x.cr().byEmployeeObl().getOrDefault(x.c().employeeId(), List.of()).stream().filter(o -> !o.compliance().equals(ComplianceEngine.COMPLIANT)).sorted(Comparator.comparing((Obligation o) -> o.deadline() == null ? LocalDate.MAX : o.deadline())).toList();
                if (open.isEmpty()) summary = Msg.f(L, "You are compliant: nothing is overdue or at risk.") + " " + rules;
                else {
                    long nc = open.stream().filter(o -> o.compliance().equals(ComplianceEngine.NON_COMPLIANT)).count();
                    String items = open.stream().limit(3).map(o -> "“" + o.title() + "” (" + Msg.f(L, "due {0}", o.deadline()) + ")").collect(Collectors.joining(", ")) + Text.more(open.size(), 3, L);
                    summary = (nc > 0 ? Msg.f(L, "You are non-compliant: {0} mandatory item(s) overdue: {1}.", nc, items) : Msg.f(L, "You are at risk: {0} item(s) due soon: {1}.", open.size(), items)) + " " + rules;
                    ev.add("employee:" + x.c().employeeId());
                }
            }
            d.put("_present", present(List.of(), List.of(src("Dashboard", base(x) + "/dashboard")), List.of(ask(x.c().role().equals("EMPLOYEE") ? "Which mandatory trainings am I missing?" : "Who in my team is non-compliant?"))));
            return ok(x, d, summary, ev);
        });

        g.add("plan_learning_goal", "A 3 to 5 course plan towards a learning goal, from the active catalogue.", List.of("EMPLOYEE"), x -> {
            Snapshot s = x.s(); String L = lang(x); String b = base(x); String topic = x.str("query") == null ? "" : x.str("query");
            List<String> words = new ArrayList<>(CatalogueSearch.words(topic));
            for (String w : new ArrayList<>(words)) for (String syn : SYN.getOrDefault(w, List.of())) if (!words.contains(syn)) words.add(syn);
            UUID me = x.c().employeeId();
            Set<String> skip = new HashSet<>(); s.activities.stream().filter(a -> me.equals(a.employeeId()) && a.completed() && a.courseId() != null).forEach(a -> skip.add(a.courseId()));
            s.requests.values().stream().filter(r -> r.employeeId().equals(me) && Actions.counts(r.state()) && r.courseId() != null).forEach(r -> skip.add(r.courseId()));
            List<Course> ranked = CatalogueSearch.rank(s.courses.values().stream().filter(c -> c.orderable() && !skip.contains(c.courseId())).toList(), String.join(" ", words));
            List<Course> pick = ranked.stream().limit(5).toList();
            List<String> ev = pick.stream().map(c -> "course:" + c.courseId()).toList();
            String path = s.pathNames.entrySet().stream().filter(e -> words.stream().anyMatch(w -> CatalogueSearch.fold(e.getValue()).contains(w))).map(Map.Entry::getValue).findFirst().orElse(null);
            List<Map<String, Object>> blocks = new ArrayList<>(); Map<String, Object> d;
            String summary;
            if (pick.size() < 1) {
                var near = closest(s, topic);
                d = map("topic", topic, "courses", List.of(), "closest", near.stream().map(Views::course).toList());
                summary = Msg.t(L, "goal.none", "I could not find courses for “{0}”. The closest ones are: {1}.", topic, near.stream().map(c -> "“" + c.title() + "”").collect(Collectors.joining(", ")));
                blocks.add(map("type", "chips", "title", "Closest matches", "items", near.stream().map(Course::title).toList()));
            } else {
                BigDecimal hours = pick.stream().map(c -> c.hours() == null ? BigDecimal.ZERO : c.hours()).reduce(BigDecimal.ZERO, BigDecimal::add), cost = pick.stream().map(c -> c.cost() == null ? BigDecimal.ZERO : c.cost()).reduce(BigDecimal.ZERO, BigDecimal::add);
                List<Map<String, Object>> items = pick.stream().map(c -> { Map<String, Object> m = new LinkedHashMap<>(Views.course(c)); m.put("approvalPath", approvalPath(c.cost() != null && c.cost().signum() > 0, L)); return m; }).toList();
                d = map("topic", topic, "courses", items, "totalHours", hours, "totalCostEur", cost, "learningPath", path);
                summary = Msg.t(L, "goal.head", "Here is a plan of {0} course(s) for “{1}” ({2} h, {3} € in total).", pick.size(), topic, h1(hours), eur(cost)) + (path == null ? "" : " " + Msg.f(L, "There is also a learning path called “{0}”.", path));
                blocks.add(table("Learning plan", List.of(col("title", "Course", "text"), col("hours", "Hours", "hours"), col("cost", "Cost", "eur"), col("approval", "Approval path", "text")), items.stream().map(m -> map("title", m.get("title"), "hours", m.get("durationHours"), "cost", m.get("costEur"), "approval", m.get("approvalPath"))).toList(), items.size(), b + "/catalogue", "Open catalogue"));
            }
            d.put("_present", present(blocks, List.of(src("Catalogue", b + "/catalogue")), List.of(ask("What is my next deadline?"))));
            return ok(x, d, summary, ev);
        });

        // course details by name (extends the id lookup) with the person's own status
        g.add("get_course_details", "Read one authorized active course by id or name, with approval path and the caller's own status.", List.of("EMPLOYEE", "MANAGER", "TRAINING"), x -> {
            Snapshot s = x.s(); String L = lang(x); String b = base(x);
            Course c = x.str("courseId") == null ? null : s.courses.get(x.str("courseId"));
            List<Course> matches = List.of();
            if (c == null && x.str("query") != null && !x.str("query").isBlank()) { matches = CatalogueSearch.rank(s.courses.values().stream().filter(Course::orderable).toList(), x.str("query")); if (!matches.isEmpty()) c = matches.get(0); }
            if (c == null || !c.orderable()) {
                String q = x.str("query") == null ? x.str("courseId") : x.str("query");
                if (x.str("query") == null) throw new ApiException(org.springframework.http.HttpStatus.NOT_FOUND, "RESOURCE_NOT_VISIBLE", "Course not visible");
                var near = closest(s, q);
                Map<String, Object> d = map("found", false, "closest", near.stream().map(Views::course).toList());
                d.put("_present", present(List.of(map("type", "chips", "title", "Closest matches", "items", near.stream().map(Course::title).toList())), List.of(src("Catalogue", b + "/catalogue")), List.of()));
                return ok(x, d, Msg.t(L, "course.notfound", "I could not find an active course for “{0}”. The closest ones: {1}.", q, near.stream().map(k -> "“" + k.title() + "”").collect(Collectors.joining(", "))), near.stream().map(k -> "course:" + k.courseId()).toList());
            }
            boolean paid = c.cost() != null && c.cost().signum() > 0;
            Map<String, Object> d = new LinkedHashMap<>(Views.course(c)); d.put("found", true); d.put("approvalPath", approvalPath(paid, L)); d.put("otherMatches", matches.stream().skip(1).limit(3).map(Course::title).toList());
            String mine = "";
            if (x.c().role().equals("EMPLOYEE")) {
                UUID me = x.c().employeeId(); final String cid = c.courseId();
                var req = s.requests.values().stream().filter(r -> r.employeeId().equals(me) && cid.equals(r.courseId()) && Actions.counts(r.state())).findFirst();
                boolean done = s.activities.stream().anyMatch(a -> me.equals(a.employeeId()) && cid.equals(a.courseId()) && a.completed());
                d.put("myRequestId", req.map(Request::requestId).orElse(null)); d.put("completedByMe", done);
                mine = done ? Msg.t(L, "course.status.completed", "You have already completed it.") : req.isPresent() ? Msg.t(L, "course.status.requested", "You have already requested it ({0}).", req.get().requestId()) : Msg.t(L, "course.status.none", "You have not requested or completed it.");
            }
            // a missing duration is said to be missing: h1 would turn it into a false "0 h"
            String duration = c.hours() == null ? Msg.f(L, "duration not recorded") : h1(c.hours()) + " h";
            String summary = Msg.t(L, "course.info", "“{0}”: {1}, {2}, {3}. Approval path: {4}.", c.title(), c.provider() == null ? "" : c.provider(), duration, paid ? eur(c.cost()) + " €" : Msg.f(L, "free"), approvalPath(paid, L)) + (mine.isEmpty() ? "" : " " + mine);
            List<Map<String, Object>> blocks = List.of(stats(List.of(tile("Duration", c.hours() == null ? "Not recorded" : duration, null), tile("Cost", paid ? eur(c.cost()) + " €" : "Free", null), tile("Approval", paid ? "Manager, Training, Finance" : "None: enrol directly", null))),
                    map("type", "pills", "items", List.of(map("label", c.title(), "url", c.url()))));
            d.put("_present", present(new ArrayList<>(blocks), List.of(src("Catalogue", b + "/catalogue")), List.of(ask("What is my next deadline?"))));
            return ok(x, d, summary, List.of("course:" + c.courseId()));
        });

        // ===================================================== APPROVALS (Manager, Training, Finance)
        g.add("get_status_reasons", "The rule, date and record behind a compliance status: own, or one person in scope.", List.of("EMPLOYEE", "MANAGER", "TRAINING"), x -> {
            UUID id = x.c().employeeId();
            if (!x.c().is("EMPLOYEE")) {
                try { id = UUID.fromString(String.valueOf(x.str("employeeId"))); } catch (Exception e) { throw ApiException.bad("INVALID_INPUT", "employeeId is required"); }
                if (!x.vis().contains(id)) throw new ApiException(org.springframework.http.HttpStatus.NOT_FOUND, "RESOURCE_NOT_VISIBLE", "Person not visible");
            }
            String L = x.str("lang") == null ? "en" : x.str("lang");
            EmpStatus st = x.cr().byEmployee().get(id);
            var all = x.cr().byEmployeeObl().getOrDefault(id, List.of()).stream().filter(o -> !"COMPLIANT".equals(o.compliance()))
                    .sorted(Comparator.comparing((Obligation o) -> !"NON_COMPLIANT".equals(o.compliance())).thenComparing(Obligation::deadline, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
            List<String> ev = new ArrayList<>(); List<Map<String, Object>> rows = new ArrayList<>();
            for (Obligation o : all.stream().limit(10).toList()) {
                ev.add("obligation:" + id + ":" + o.key());
                boolean cert = "CERTIFICATION".equals(o.kind()), overdue = "NON_COMPLIANT".equals(o.compliance());
                String rule = cert ? (overdue ? Msg.f(L, "The certification expired and no renewal is validated.") : Msg.f(L, "The certification expires within {0} days.", x.s().config.warnCert()))
                        : overdue ? Msg.f(L, "Mandatory: the due date passed with no completion on record.") : Msg.f(L, "Mandatory: due soon and not completed.");
                String from = o.sources().stream().map(s -> s.startsWith("PIFOR:") ? Msg.f(L, "PIFOR rule {0}", s.substring(6)) : s.startsWith("ASSIGNMENT:") ? Msg.f(L, "Mandatory assignment") : Msg.f(L, "Certification record {0}", s.substring(s.indexOf(':') + 1)))
                        .distinct().collect(Collectors.joining(", "));
                rows.add(map("title", o.title(), "status", o.compliance(), "deadline", o.deadline(), "rule", rule, "source", from,
                        "record", o.evidence() != null ? o.evidence() : Msg.f(L, "No completion record")));
            }
            String summary = st != null && st.eligibilityUnresolved() && all.isEmpty() ? Msg.f(L, "The eligibility rules for this business unit are not resolved, so the status cannot be confirmed.")
                    : all.isEmpty() ? Msg.f(L, "Nothing is overdue or at risk: every obligation is completed or not yet due.")
                    : Msg.f(L, "{0} obligation(s) are behind this status, as of {1}. Each one shows its rule, due date and record.", all.size(), x.s().config.referenceDate());
            return ToolGateway.ok(x, map("items", rows, "total", all.size(), "employeeId", id), summary, ev);
        });
        g.add("get_pending_approvals", "Requests waiting for the caller's decision, with SLA and escalation.", List.of("MANAGER", "TRAINING", "FINANCE"), x -> {
            Snapshot s = x.s(); String L = lang(x); String b = base(x); boolean fin = x.c().role().equals("FINANCE");
            List<Map<String, Object>> items = workflow.list(x.c(), "PENDING", x.c().role(), null, 0, 100).items();
            List<Map<String, Object>> rows = new ArrayList<>();
            for (var it : items) {
                Request r = s.requests.get(String.valueOf(it.get("id"))); if (r == null) continue;
                Map<String, Object> m = new LinkedHashMap<>(); m.put("id", r.requestId()); m.put("employeeName", it.get("employeeName")); m.put("courseTitle", it.get("courseTitle")); m.put("costEur", r.cost()); m.put("paid", r.paid());
                m.put("waitingDays", it.get("waitingDays")); m.put("slaDays", it.get("slaDays")); m.put("escalated", it.get("escalated")); m.put("version", r.version()); m.put("onBehalfOf", it.get("onBehalfOf"));
                m.put("zeroCost", r.cost() == null || r.cost().signum() == 0); m.put("route", b + "/approvals/" + r.requestId());
                String an = anomaly(s, r, L); m.put("anomaly", an); rows.add(m);
            }
            rows.sort(Comparator.comparing((Map<String, Object> m) -> ((Number) m.get("waitingDays")).longValue()).reversed().thenComparing(m -> String.valueOf(m.get("id"))));
            long esc = rows.stream().filter(m -> Boolean.TRUE.equals(m.get("escalated"))).count(); long zero = rows.stream().filter(m -> Boolean.TRUE.equals(m.get("zeroCost"))).count(); long anomalies = rows.stream().filter(m -> m.get("anomaly") != null).count();
            String summary = rows.isEmpty() ? Msg.t(L, "approvals.none", "Nothing is waiting for your decision.")
                    : Msg.t(L, "approvals.some", "{0} waiting for your decision{1}.", Msg.count(L, rows.size(), "request", "request is", "requests are"), esc > 0 ? Msg.t(L, "approvals.escalated", ", {0} of them escalated", esc) : "")
                    + " " + rows.stream().limit(4).map(m -> m.get("id") + " (" + m.get("employeeName") + ", " + m.get("waitingDays") + " d)").collect(Collectors.joining("; ")) + (rows.size() > 4 ? " …" : ".") + (zero > 0 ? " " + Msg.t(L, "approvals.free", "{0} cost nothing.", zero) : "") + (fin && anomalies > 0 ? " " + Msg.t(L, "approvals.unusual", "{0} with an unusual cost.", anomalies) : "");
            List<Map<String, Object>> tr = new ArrayList<>();
            for (var m : rows) { Map<String, Object> t = map("id", link(m.get("id"), (String) m.get("route")), "person", m.get("employeeName"), "course", m.get("courseTitle"), "cost", m.get("costEur"), "waiting", m.get("waitingDays") + " / " + m.get("slaDays"), "state", Boolean.TRUE.equals(m.get("escalated")) ? "ESCALATED" : "PENDING"); if (fin) t.put("note", m.get("anomaly")); tr.add(t); }
            List<Map<String, Object>> cols = new ArrayList<>(List.of(col("id", "Request", "link"), col("person", "Person", "text"), col("course", "Course", "text"), col("cost", "Cost", "eur"), col("waiting", "Waiting / SLA (days)", "text"), col("state", "State", "status")));
            if (fin) cols.add(col("note", "Check", "text"));
            List<Map<String, Object>> blocks = new ArrayList<>(); if (!tr.isEmpty()) blocks.add(table("Waiting for you", cols, tr, tr.size(), b + "/approvals", "Open approvals"));
            Map<String, Object> d = map("items", rows, "escalated", esc, "zeroCost", zero);
            List<Map<String, Object>> follow = new ArrayList<>(); if (!rows.isEmpty()) follow.add(open("Open approvals", b + "/approvals")); if (zero > 1 && !fin) follow.add(ask("Approve all zero-cost requests")); if (fin) follow.add(ask("Which requests have an unusual cost?"));
            d.put("_present", present(blocks, List.of(src("Approvals", b + "/approvals")), follow));
            return ok(x, d, summary, rows.stream().map(m -> "request:" + m.get("id")).toList());
        });

        g.add("get_request_details", "One request visible to the caller (for page context).", List.of("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE"), x -> {
            Map<String, Object> r = workflow.get(x.c(), String.valueOf(x.str("requestId")));
            String L = lang(x), state = Msg.f(L, String.valueOf(r.get("state")).toLowerCase(Locale.ROOT));
            String summary = r.get("currentStage") == null ? Msg.f(L, "{0}: {1} for {2}, {3} €, {4}.", r.get("id"), r.get("courseTitle"), r.get("employeeName"), eur(bd(r.get("costEur"))), state)
                    : Msg.f(L, "{0}: {1} for {2}, {3} €, {4} at the {5} stage, waiting {6} days.", r.get("id"), r.get("courseTitle"), r.get("employeeName"), eur(bd(r.get("costEur"))), state, stageLabel(String.valueOf(r.get("currentStage")), L), r.get("waitingDays"));
            Map<String, Object> d = new LinkedHashMap<>(r); d.put("_present", present(List.of(), List.of(src("Request", base(x) + (x.c().is("EMPLOYEE") ? "/requests/" : "/approvals/") + r.get("id"))), List.of()));
            return ok(x, d, summary, List.of("request:" + r.get("id")));
        });

        // ===================================================== MANAGER
        g.add("get_team_trend", "Direct-report compliance now against one month earlier.", List.of("MANAGER"), x -> {
            Snapshot s = x.s(); LocalDate ref = s.config.referenceDate(), before = ref.minusMonths(1);
            Map<String, Long> now = statusCounts(x.cr(), x.vis()), prev = statusCounts(engine.compute(s, before), x.vis());
            List<String> parts = new ArrayList<>();
            for (String k : List.of("NON_COMPLIANT", "AT_RISK", "COMPLIANT")) { long a = now.getOrDefault(k, 0L), p = prev.getOrDefault(k, 0L); parts.add(Text.label(k, lang(x)) + " " + a + " (" + (a - p >= 0 ? "+" : "") + (a - p) + ")"); }
            Map<String, Object> d = map("now", now, "before", prev, "since", before.toString());
            d.put("_present", present(List.of(), List.of(src("Trends", base(x) + "/trends")), List.of()));
            return ok(x, d, Msg.f(lang(x), "Since {0}: {1}.", before, String.join(", ", parts)), List.of("team:" + x.c().employeeId()));
        });
        g.add("get_team_needs", "Courses most needed by direct reports (open mandatory items).", List.of("MANAGER"), x -> {
            Snapshot s = x.s(); Map<String, int[]> by = new LinkedHashMap<>(); Map<String, String> names = new HashMap<>();
            for (UUID id : x.vis()) for (Obligation o : x.cr().byEmployeeObl().getOrDefault(id, List.of())) {
                if (!o.kind().equals("TRAINING") || o.compliance().equals(ComplianceEngine.COMPLIANT) || "COMPLETED".equals(o.trainingStatus())) continue;
                int[] c = by.computeIfAbsent(o.refId(), k -> new int[2]); c[0]++; if (o.compliance().equals(ComplianceEngine.NON_COMPLIANT)) c[1]++; names.put(o.refId(), o.title());
            }
            List<Map<String, Object>> rows = by.entrySet().stream().sorted((a, b2) -> Integer.compare(b2.getValue()[0], a.getValue()[0])).map(e -> map("courseId", e.getKey(), "title", names.get(e.getKey()), "people", e.getValue()[0], "overdue", e.getValue()[1])).toList();
            String summary = rows.isEmpty() ? Msg.f(lang(x), "Your team has no open mandatory training.") : Msg.f(lang(x), "Most needed by your team: {0}.", rows.stream().limit(3).map(m -> Msg.f(lang(x), "“{0}” ({1} people)", m.get("title"), m.get("people"))).collect(Collectors.joining(", ")));
            List<Map<String, Object>> blocks = new ArrayList<>(); if (!rows.isEmpty()) blocks.add(table("Courses your team needs most", List.of(col("title", "Course", "text"), col("people", "People", "number"), col("overdue", "Overdue", "number")), rows.stream().map(m -> map("title", m.get("title"), "people", m.get("people"), "overdue", m.get("overdue"))).toList(), rows.size(), base(x) + "/heatmap", "Open team heatmap"));
            Map<String, Object> d = map("items", rows); d.put("_present", present(blocks, List.of(src("Team heatmap", base(x) + "/heatmap")), List.of(ask("Who in my team is non-compliant?"))));
            return ok(x, d, summary, List.of("team:" + x.c().employeeId()));
        });
        g.add("get_team_availability", "Which direct reports have no mandatory deadline in a month (the datasets hold no leave or calendar data).", List.of("MANAGER"), x -> {
            Snapshot s = x.s(); LocalDate ref = s.config.referenceDate(); int mo = x.str("month") == null ? ref.plusMonths(1).getMonthValue() : Integer.parseInt(x.str("month"));
            int year = mo >= ref.getMonthValue() ? ref.getYear() : ref.getYear() + 1;
            List<Map<String, Object>> rows = new ArrayList<>();
            for (UUID id : x.vis()) {
                long n = x.cr().byEmployeeObl().getOrDefault(id, List.of()).stream().filter(o -> !"COMPLETED".equals(o.trainingStatus()) && o.deadline() != null && o.deadline().getMonthValue() == mo && o.deadline().getYear() == year).count();
                Emp e = s.emp(id); rows.add(map("name", e == null ? "?" : e.name(), "deadlines", n, "available", n == 0));
            }
            rows.sort(Comparator.comparing((Map<String, Object> m) -> (Boolean) m.get("available")).reversed().thenComparing(m -> String.valueOf(m.get("name"))));
            long free = rows.stream().filter(m -> (Boolean) m.get("available")).count();
            String L = lang(x), mname = java.time.Month.of(mo).getDisplayName(java.time.format.TextStyle.FULL, locale(L));
            String summary = Msg.f(L, "{0} of {1} people have no mandatory deadline in {2} {3}. Leave and calendars are not in the data, so this only reflects mandatory deadlines.", free, rows.size(), mname, year);
            Map<String, Object> d = map("month", mo, "year", year, "items", rows);
            d.put("_present", present(List.of(table(Msg.f(L, "Availability in {0}", mname), List.of(col("name", "Person", "text"), col("deadlines", "Deadlines", "number"), col("state", "Availability", "text")), rows.stream().map(m -> map("name", m.get("name"), "deadlines", m.get("deadlines"), "state", (Boolean) m.get("available") ? "Available" : "Has deadlines")).toList(), rows.size(), base(x) + "/heatmap", "Open team heatmap")), List.of(src("Team heatmap", base(x) + "/heatmap")), List.of()));
            return ok(x, d, summary, List.of("team:" + x.c().employeeId()));
        });
        g.add("get_delegation_candidates", "People who hold the Manager role and could receive a delegation.", List.of("MANAGER"), x -> {
            var l = jdbc.queryForList("select distinct e.id, e.full_name as name from user_role ur join user_account ua on ua.id = ur.user_id join employee e on e.id = ua.employee_id where ur.role = 'MANAGER' and e.id <> ? order by e.full_name", x.c().employeeId());
            Map<String, Object> d = map("items", l); d.put("_present", present(List.of(), List.of(src("Delegations", base(x) + "/delegations")), List.of()));
            return ok(x, d, Msg.f(lang(x), "{0} managers can receive a delegation.", l.size()), List.of("delegation:candidates"));
        });

        // ===================================================== TRAINING
        g.add("get_compliance_ranking", "All business units ranked by employee compliance rate, ascending or descending.", List.of("TRAINING"), x -> {
            String order = "desc".equals(x.str("query")) ? "desc" : "asc";
            var k = kpis.compute(x.vis(), new KpiService.Filter(null, null, null, null));
            @SuppressWarnings("unchecked") var comp = (Map<String, Object>) k.get("compliance");
            @SuppressWarnings("unchecked") List<Map<String, Object>> bus = new ArrayList<>((List<Map<String, Object>>) comp.get("byBusinessUnit"));
            int all = bus.size(); bus.removeIf(m -> ((Map<?, ?>) m.get("employeeRate")).get("value") == null); int noData = all - bus.size();
            Comparator<Map<String, Object>> cmp = Comparator.comparing(m -> { Object v = ((Map<?, ?>) m.get("employeeRate")).get("value"); return v == null ? new BigDecimal("999") : (BigDecimal) v; });
            bus.sort(order.equals("asc") ? cmp.thenComparing(m -> String.valueOf(m.get("businessUnit"))) : cmp.reversed().thenComparing(m -> String.valueOf(m.get("businessUnit"))));
            List<Map<String, Object>> rows = new ArrayList<>(); for (var u : bus) { var r = (Map<?, ?>) u.get("employeeRate"); rows.add(map("bu", u.get("businessUnit"), "people", u.get("activeEmployees"), "rate", r.get("display") + "%", "ratio", r.get("numerator") + "/" + r.get("denominator"))); }
            int shown = Math.min(rows.size(), AssistantBlocks.MAX_ROWS);
            String L = lang(x), def = Msg.f(L, "Employee compliance rate = employees compliant (including at risk) / employees with obligations, as in Analytics.");
            String summary = Msg.f(L, order.equals("asc") ? "Lowest compliance first, showing {0} of {1} business units: {2}." : "Highest compliance first, showing {0} of {1} business units: {2}.", shown, rows.size(), rows.stream().limit(5).map(m -> m.get("bu") + " " + m.get("rate")).collect(Collectors.joining(", "))) + " " + (noData > 0 ? Msg.f(L, "{0} unit(s) with no rate (no obligations) left out.", noData) + " " : "") + def;
            Map<String, Object> d = map("order", order, "total", rows.size(), "rows", rows, "definition", def);
            d.put("_present", present(List.of(table(order.equals("asc") ? "Lowest compliance first" : "Highest compliance first", List.of(col("bu", "Business unit", "text"), col("people", "Active people", "number"), col("rate", "Employee rate", "text"), col("ratio", "Compliant / total", "text")), rows, rows.size(), base(x) + "/executive", "Open Analytics")), List.of(src("Analytics", base(x) + "/executive")), List.of(ask("Which obligations are overdue?"))));
            return ok(x, d, summary, List.of("kpi:rev" + x.s().config.revision()));
        });
        g.add("get_compliance_breakdown", "Compliance for one business unit by obligation, or company-wide by course.", List.of("TRAINING"), x -> {
            Snapshot s = x.s(); String bu = x.str("bu");
            Map<String, long[]> by = new LinkedHashMap<>(); long num = 0, den = 0;
            for (UUID id : x.vis()) {
                Emp e = s.emp(id); if (e == null || bu != null && !bu.equalsIgnoreCase(e.bu() == null ? "Unknown" : e.bu())) continue;
                for (Obligation o : x.cr().byEmployeeObl().getOrDefault(id, List.of())) {
                    long[] c = by.computeIfAbsent(String.valueOf(o.title()), k -> new long[2]); c[1]++; den++;
                    if (!o.compliance().equals(ComplianceEngine.NON_COMPLIANT)) { c[0]++; num++; }
                }
            }
            List<Map<String, Object>> rows = by.entrySet().stream().map(e -> map("title", e.getKey(), "rate", e.getValue()[1] == 0 ? "N/A" : String.format(Locale.ROOT, "%.1f%%", e.getValue()[0] * 100.0 / e.getValue()[1]), "ratio", e.getValue()[0] + "/" + e.getValue()[1], "_r", e.getValue()[1] == 0 ? 0.0 : e.getValue()[0] * 1.0 / e.getValue()[1]))
                    .sorted(Comparator.comparingDouble((Map<String, Object> m) -> (Double) m.get("_r")).thenComparing(m -> String.valueOf(m.get("title")))).peek(m -> m.remove("_r")).toList();
            String L = lang(x), def = Msg.f(L, "Obligation compliance rate = obligations compliant (including at risk) / all obligations, as in Analytics.");
            String where = bu == null ? Msg.f(L, "the company") : bu;
            String overall = bu == null ? "" : unitRate(x, bu, L) + " ";
            String summary = den == 0 ? Msg.f(L, "No obligations found for {0}.", where) : overall + Msg.f(L, "For {0}: {1} of {2} obligations are compliant. Lowest: {3}.", where, String.format(Locale.ROOT, "%.1f%%", num * 100.0 / den), den, rows.stream().limit(3).map(m -> "“" + m.get("title") + "” " + m.get("rate")).collect(Collectors.joining(", "))) + " " + def;
            Map<String, Object> d = map("scope", where, "rows", rows, "definition", def);
            d.put("_present", present(rows.isEmpty() ? List.of() : List.of(table(Msg.f(L, "Compliance by obligation: {0}", where), List.of(col("title", "Obligation", "text"), col("rate", "Rate", "text"), col("ratio", "Compliant / total", "text")), rows, rows.size(), base(x) + "/compliance", "Open compliance")), List.of(src("Compliance", base(x) + "/compliance")), List.of(ask("Which business units have the lowest compliance?"))));
            return ok(x, d, summary, List.of("kpi:rev" + s.config.revision()));
        });
        g.add("get_catalogue_health", "Catalogue checks: courses without enrolments, suspended courses.", List.of("TRAINING"), x -> {
            Snapshot s = x.s(); String kind = x.str("query") == null ? "NO_ENROLMENTS" : x.str("query");
            List<Course> l;
            if (kind.equals("SUSPENDED")) l = s.courses.values().stream().filter(c -> c.active() && c.suspended()).toList();
            else { Set<String> used = new HashSet<>(); s.activities.forEach(a -> { if (a.courseId() != null) used.add(a.courseId()); }); s.assignments.forEach(a -> used.add(a.courseId())); s.requests.values().forEach(r -> { if (r.courseId() != null) used.add(r.courseId()); }); l = s.courses.values().stream().filter(c -> c.orderable() && !used.contains(c.courseId())).toList(); }
            String L = lang(x);
            List<Map<String, Object>> rows = l.stream().map(c -> map("title", c.title(), "category", c.category(), "hours", c.hours(), "cost", c.cost())).toList();
            String summary = l.isEmpty() ? Msg.f(L, kind.equals("SUSPENDED") ? "No active course is suspended." : "No course is without enrolments.")
                    : Msg.f(L, kind.equals("SUSPENDED") ? "{0} active courses are suspended: {1}." : "{0} orderable courses have no enrolments, assignments or requests: {1}.", l.size(), l.stream().limit(5).map(c -> "“" + c.title() + "”").collect(Collectors.joining(", ")) + Text.more(l.size(), 5, L));
            Map<String, Object> d = map("kind", kind, "items", rows); d.put("_present", present(rows.isEmpty() ? List.of() : List.of(table(kind.equals("SUSPENDED") ? "Suspended courses" : "Courses without enrolments", List.of(col("title", "Course", "text"), col("category", "Category", "text"), col("hours", "Hours", "hours"), col("cost", "Cost", "eur")), rows, rows.size(), base(x) + "/catalogue", "Open catalogue")), List.of(src("Catalogue", base(x) + "/catalogue")), List.of()));
            return ok(x, d, summary, l.stream().limit(50).map(c -> "course:" + c.courseId()).toList());
        });
        g.add("get_whatif", "What would change if the reference date moved (preview only, nothing is saved).", List.of("TRAINING"), x -> {
            Snapshot s = x.s(); Config cur = s.config; String ds = x.str("date");
            if (ds == null || ds.isBlank()) return ok(x, map("needsDate", true), Msg.f(lang(x), "Tell me the date to test, for example “What changes if the reference date moves to 2027-01-15?”."), List.of());
            LocalDate nd;
            try { nd = LocalDate.parse(ds); } catch (java.time.format.DateTimeParseException e) { throw ApiException.bad("INVALID_INPUT", "date must be a date like 2027-01-15"); }
            Config n = new Config(cur.revision() + 1, nd, cur.intervalStart(), cur.intervalEnd(), cur.shortHours(), cur.warnShort(), cur.warnLong(), cur.warnCert(), cur.initialDeadlineDays(), cur.atRiskCompliant(), cur.reminderDays(), cur.trainingApprover(), cur.financeApprover());
            Snapshot s2 = s.withConfig(n);
            Map<String, Object> cmp = new LinkedHashMap<>(trends.compare(s, s2, cur.referenceDate(), nd));
            long u1 = engine.compute(s, cur.referenceDate()).byEmployee().values().stream().filter(e -> e.status().equals(ComplianceEngine.UNRESOLVED)).count(), u2 = engine.compute(s2, nd).byEmployee().values().stream().filter(e -> e.status().equals(ComplianceEngine.UNRESOLVED)).count();
            cmp.put("unresolvedNow", u1); cmp.put("unresolvedAfter", u2); cmp.put("proposedReferenceDate", nd.toString());
            String summary = Msg.f(lang(x), "If the reference date moved from {0} to {1}: {2} people change status, {3} obligations change, and unresolved people go from {4} to {5}. This is a preview; nothing is saved.", cur.referenceDate(), nd, cmp.get("employeesChanging"), cmp.get("obligationsChanging"), u1, u2);
            cmp.put("_present", present(List.of(), List.of(src("Configuration", base(x) + "/configuration")), List.of(open("Open Configuration", base(x) + "/configuration"))));
            return ok(x, cmp, summary, List.of("configuration:" + cur.revision()));
        });
        g.add("get_import_summary", "Latest import jobs per adapter with counts (summary only, no side effects).", List.of("TRAINING"), x -> {
            var l = jdbc.queryForList("select distinct on (adapter) adapter, status, rows_read as \"rowsRead\", rows_loaded as \"rowsLoaded\", rows_rejected as \"rowsRejected\", started_at as \"startedAt\" from import_job order by adapter, started_at desc");
            long rejected = l.stream().mapToLong(m -> ((Number) m.get("rowsRejected")).longValue()).sum();
            Map<String, Object> d = map("items", l);
            d.put("_present", present(List.of(table("Latest import per source", List.of(col("adapter", "Source", "text"), col("status", "Status", "status"), col("loaded", "Loaded", "number"), col("rejected", "Rejected", "number")), l.stream().map(m -> map("adapter", m.get("adapter"), "status", m.get("status"), "loaded", m.get("rowsLoaded"), "rejected", m.get("rowsRejected"))).toList(), l.size(), base(x) + "/imports", "Open Imports")), List.of(src("Imports", base(x) + "/imports")), List.of(ask("What are the import diagnostics?"))));
            return ok(x, d, l.isEmpty() ? Msg.f(lang(x), "No import has run yet.") : Msg.f(lang(x), "Latest import per source: {0} sources, {1} rejected rows in total. This is a summary only; a real dry run needs a file (Imports > Preview).", l.size(), rejected), List.of("import_job:latest"));
        });
        g.add("get_request_audit", "Who decided one request, and when.", List.of("TRAINING"), x -> {
            Snapshot s = x.s(); String id = String.valueOf(x.str("requestId")); Request r = s.requests.get(id);
            if (r == null) return ok(x, map("found", false), Msg.f(lang(x), "I cannot find request {0}.", id), List.of());
            List<Map<String, Object>> ds = new ArrayList<>();
            for (Decision dc : r.decisions()) { Emp a = dc.actor() == null ? null : s.emp(dc.actor()); ds.add(map("role", dc.role(), "decision", dc.decision(), "date", String.valueOf(dc.date()), "actor", a == null ? null : a.name(), "comment", dc.comment(), "onBehalfOf", dc.onBehalfOf() == null || s.emp(dc.onBehalfOf()) == null ? null : s.emp(dc.onBehalfOf()).name())); }
            String L = lang(x), state = Msg.f(L, r.state().toLowerCase(Locale.ROOT));
            String summary = r.decisions().isEmpty() ? Msg.f(L, "{0} ({1}) is {2} with no decision yet.", r.requestId(), courseTitle(s, r), state)
                    : Msg.f(L, "{0} ({1}) is {2}: {3}.", r.requestId(), courseTitle(s, r), state, ds.stream().map(m -> Msg.f(L, "{0} {1} by {2} on {3}", m.get("role"), Msg.f(L, String.valueOf(m.get("decision")).toLowerCase(Locale.ROOT)), m.get("actor") == null ? Msg.f(L, "approver not recorded") : m.get("actor"), m.get("date"))).collect(Collectors.joining("; ")));
            Map<String, Object> d = map("found", true, "id", r.requestId(), "state", r.state(), "decisions", ds);
            d.put("_present", present(List.of(table(Msg.f(L, "Decisions on {0}", r.requestId()), List.of(col("role", "Stage", "text"), col("decision", "Decision", "status"), col("actor", "By", "text"), col("date", "Date", "date")), ds.stream().map(m -> map("role", m.get("role"), "decision", m.get("decision"), "actor", m.get("actor"), "date", m.get("date"))).toList(), ds.size(), null, null)), List.of(src("Request", base(x) + "/approvals/" + r.requestId()), src("Audit", base(x) + "/audit")), List.of()));
            return ok(x, d, summary, List.of("request:" + r.requestId()));
        });
        g.add("get_assistant_changes", "What the assistant changed (confirmed actions) in the last days.", List.of("TRAINING"), x -> {
            int days = x.str("days") == null ? 7 : Math.max(1, Math.min(90, Integer.parseInt(x.str("days"))));
            var l = jdbc.queryForList("select at, actor_role as \"actorRole\", entity_id as \"entityId\", after_json::text as \"after\" from audit_event where action = 'ASSISTANT_ACTION_CONFIRMED' and at > now() - make_interval(days => ?) order by at desc limit 50", days);
            Map<String, Long> byKind = new TreeMap<>();
            for (var m : l) { String a = String.valueOf(m.get("after")); String kind = a.contains("\"kind\"") ? a.replaceAll(".*\"kind\"\\s*:\\s*\"([A-Z_]+)\".*", "$1") : "OTHER"; byKind.merge(kind, 1L, Long::sum); }
            String summary = l.isEmpty() ? Msg.f(lang(x), "The assistant has not changed anything in the last {0} days.", days) : Msg.f(lang(x), "In the last {0} days the assistant made {1} confirmed change(s): {2}. Each was confirmed by a person and is in the audit log.", days, l.size(), byKind.entrySet().stream().map(e -> e.getValue() + " " + e.getKey().toLowerCase(Locale.ROOT).replace('_', ' ')).collect(Collectors.joining(", ")));
            Map<String, Object> d = map("days", days, "total", l.size(), "byKind", byKind);
            d.put("_present", present(List.of(), List.of(src("Audit", base(x) + "/audit?action=ASSISTANT_ACTION_CONFIRMED")), List.of(open("Open the audit log", base(x) + "/audit?action=ASSISTANT_ACTION_CONFIRMED"))));
            return ok(x, d, summary, List.of("audit"));
        });

        // ===================================================== FINANCE
        g.add("get_budget_status", "Budget, spent, forecast and remaining per business unit for the year.", List.of("TRAINING", "FINANCE"), x -> {
            String L = lang(x); String bu = x.str("bu"); boolean over = "over".equals(x.str("query")) || "true".equals(x.str("over"));
            Map<String, Object> rep = budget.report(x.c(), null); int year = ((Number) rep.get("year")).intValue();
            @SuppressWarnings("unchecked") List<Map<String, Object>> bus = (List<Map<String, Object>>) rep.get("businessUnits");
            List<Map<String, Object>> sel = bus.stream().filter(m -> bu == null || bu.equalsIgnoreCase(String.valueOf(m.get("businessUnit")))).filter(m -> !over || Boolean.TRUE.equals(m.get("overBudget"))).toList();
            boolean anyBudget = bus.stream().anyMatch(m -> bd(m.get("budget")).signum() > 0);
            String summary;
            if (!anyBudget) {
                // for one business unit, its own figures; a unit with no line has spent nothing
                BigDecimal spent = bu == null ? bd(((Map<?, ?>) rep.get("total")).get("spent")) : sel.stream().map(m -> bd(m.get("spent"))).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal forecast = bu == null ? bd(((Map<?, ?>) rep.get("total")).get("forecast")) : sel.stream().map(m -> bd(m.get("forecast"))).reduce(BigDecimal.ZERO, BigDecimal::add);
                summary = Msg.t(L, "budget.none", "No budget defined for {0}.", year) + (bu == null ? "" : " (" + bu + ")") + " " + Msg.t(L, "budget.noremaining", "Spent {0} € and forecast {1} € are shown without a remaining value.", eur(spent), eur(forecast));
            }
            else if (over) summary = sel.isEmpty() ? Msg.f(L, "No business unit is over budget for {0}.", year) : Msg.f(L, "{0} business unit(s) are over budget: {1}.", sel.size(), sel.stream().limit(5).map(m -> m.get("businessUnit") + " (" + eur(bd(m.get("remaining"))) + " €)").collect(Collectors.joining(", ")));
            else if (bu != null && sel.isEmpty()) summary = Msg.f(L, "I cannot find business unit {0} in the {1} budget.", bu, year);
            else if (bu != null) { var m = sel.get(0); summary = bd(m.get("budget")).signum() == 0 ? Msg.t(L, "budget.none", "No budget defined for {0}.", year) + " (" + m.get("businessUnit") + ")" : Msg.t(L, "budget.bu", "{0}: budget {1} €, spent {2} €, forecast {3} €, remaining {4} €.", m.get("businessUnit"), eur(bd(m.get("budget"))), eur(bd(m.get("spent"))), eur(bd(m.get("forecast"))), eur(bd(m.get("remaining")))); }
            else { var t = (Map<?, ?>) rep.get("total"); summary = Msg.f(L, "Budget {0}: {1} €, spent {2} €, forecast (pending approval) {3} €, remaining {4} €.", year, eur(bd(t.get("budget"))), eur(bd(t.get("spent"))), eur(bd(t.get("forecast"))), eur(bd(t.get("remaining")))); }
            List<Map<String, Object>> rows = new ArrayList<>();
            for (var m : sel) { boolean none = bd(m.get("budget")).signum() == 0; rows.add(map("bu", m.get("businessUnit"), "budget", none ? Msg.f(L, "No budget") : m.get("budget"), "spent", m.get("spent"), "forecast", m.get("forecast"), "remaining", none ? Msg.f(L, "No budget") : m.get("remaining"), "used", m.get("usedPct") == null ? null : m.get("usedPct") + "%")); }
            Map<String, Object> d = map("year", year, "items", sel, "definition", rep.get("definition"), "anyBudget", anyBudget);
            d.put("_present", present(rows.isEmpty() ? List.of() : List.of(table(Msg.f(L, "Budget {0}", year), List.of(col("bu", "Business unit", "text"), col("budget", "Budget", "eur"), col("spent", "Spent", "eur"), col("forecast", "Forecast", "eur"), col("remaining", "Remaining", "eur"), col("used", "Used", "text")), rows, rows.size(), base(x) + "/budget", "Open Budget")), List.of(src("Budget", base(x) + "/budget")), List.of(ask("Which business units are over budget?"))));
            return ok(x, d, summary + " " + Msg.f(L, String.valueOf(rep.get("definition"))), List.of("budget:" + year));
        });
        g.add("get_spend_breakdown", "Approved spend by provider, or this year against last year.", List.of("TRAINING", "FINANCE"), x -> {
            Snapshot s = x.s(); int year = s.config.referenceDate().getYear(); String dim = x.str("query") == null ? "provider" : x.str("query");
            List<Request> paid = s.requests.values().stream().filter(r -> "APPROVED".equals(r.state()) && r.cost() != null && r.cost().signum() > 0 && r.date() != null).filter(r -> x.c().is("TRAINING") || r.decisions().stream().anyMatch(dc -> dc.role().equals("FINANCE"))).toList();
            Map<String, Object> d; String summary, L = lang(x); List<Map<String, Object>> blocks = new ArrayList<>();
            if (dim.equals("year")) {
                BigDecimal a = paid.stream().filter(r -> r.date().getYear() == year).map(Request::cost).reduce(BigDecimal.ZERO, BigDecimal::add), b2 = paid.stream().filter(r -> r.date().getYear() == year - 1).map(Request::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
                summary = b2.signum() == 0 ? Msg.f(L, "Approved spend in {0} is {1} €. There is no approved spend recorded for {2}, so there is nothing to compare with.", year, eur(a), year - 1) : Msg.f(L, "Approved spend: {0} € in {1} against {2} € in {3}.", eur(a), year, eur(b2), year - 1);
                d = map("year", year, "thisYear", a, "lastYear", b2);
                blocks.add(stats(List.of(tile(String.valueOf(year), eur(a) + " €", null), tile(String.valueOf(year - 1), eur(b2) + " €", null))));
            } else if (dim.equals("bu")) {
                Map<String, BigDecimal> by = new TreeMap<>();
                for (Request r : paid) if (r.date().getYear() == year) { Emp e = s.emp(r.employeeId()); by.merge(e == null || e.bu() == null ? "Unknown" : e.bu(), r.cost(), BigDecimal::add); }
                List<Map<String, Object>> rows = by.entrySet().stream().sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed()).map(e -> map("bu", e.getKey(), "spent", e.getValue())).toList();
                summary = rows.isEmpty() ? Msg.f(L, "No approved spend recorded for {0}.", year) : Msg.f(L, "Approved spend {0} by business unit: {1}.", year, rows.stream().limit(5).map(m -> m.get("bu") + " " + eur(bd(m.get("spent"))) + " €").collect(Collectors.joining(", ")));
                d = map("year", year, "items", rows);
                if (!rows.isEmpty()) blocks.add(table(Msg.f(L, "Spend by business unit {0}", year), List.of(col("bu", "Business unit", "text"), col("spent", "Spent", "eur")), rows, rows.size(), null, null));
            } else {
                Map<String, BigDecimal> by = new TreeMap<>();
                for (Request r : paid) if (r.date().getYear() == year) { Course c = r.courseId() == null ? null : s.courses.get(r.courseId()); by.merge(c == null || c.provider() == null ? "Unknown" : c.provider(), r.cost(), BigDecimal::add); }
                List<Map<String, Object>> rows = by.entrySet().stream().sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed()).map(e -> map("provider", e.getKey(), "spent", e.getValue())).toList();
                summary = rows.isEmpty() ? Msg.f(L, "No approved spend recorded for {0}.", year) : Msg.f(L, "Approved spend {0} by provider: {1}.", year, rows.stream().limit(5).map(m -> m.get("provider") + " " + eur(bd(m.get("spent"))) + " €").collect(Collectors.joining(", ")));
                d = map("year", year, "items", rows);
                if (!rows.isEmpty()) blocks.add(table(Msg.f(L, "Spend by provider {0}", year), List.of(col("provider", "Provider", "text"), col("spent", "Spent", "eur")), rows, rows.size(), null, null));
            }
            d.put("_present", present(blocks, List.of(src("Budget", base(x) + "/budget")), List.of()));
            return ok(x, d, summary, List.of("budget:" + year));
        });
        g.add("get_largest_pending", "Largest requests still pending approval.", List.of("TRAINING", "FINANCE"), x -> {
            Snapshot s = x.s(); String b = base(x);
            List<Map<String, Object>> items = workflow.list(x.c(), "PENDING", null, null, 0, 100).items();
            List<Map<String, Object>> rows = items.stream().filter(m -> bd(m.get("costEur")).signum() > 0).sorted(Comparator.comparing((Map<String, Object> m) -> bd(m.get("costEur"))).reversed()).limit(5).map(m -> map("id", link(m.get("id"), b + "/approvals/" + m.get("id")), "person", m.get("employeeName"), "course", m.get("courseTitle"), "cost", m.get("costEur"), "stage", m.get("currentStage"))).toList();
            String summary = rows.isEmpty() ? Msg.f(lang(x), "No paid request is pending.") : Msg.f(lang(x), "Largest pending: {0}.", rows.stream().limit(3).map(m -> ((Map<?, ?>) m.get("id")).get("text") + " " + eur(bd(m.get("cost"))) + " €").collect(Collectors.joining(", ")));
            Map<String, Object> d = map("items", rows);
            d.put("_present", present(rows.isEmpty() ? List.of() : List.of(table("Largest pending requests", List.of(col("id", "Request", "link"), col("person", "Person", "text"), col("course", "Course", "text"), col("cost", "Cost", "eur"), col("stage", "At stage", "text")), rows, rows.size(), b + "/approvals", "Open approvals")), List.of(src("Approvals", b + "/approvals")), List.of()));
            return ok(x, d, summary, List.of("approvals"));
        });
        g.add("get_spend_history", "Decisions made by Finance in a month and the approved spend.", List.of("TRAINING", "FINANCE"), x -> {
            Snapshot s = x.s(); LocalDate ref = s.config.referenceDate(); int off = x.str("query") == null ? 0 : Integer.parseInt(x.str("query"));
            LocalDate first = ref.withDayOfMonth(1).plusMonths(off), last = first.plusMonths(1).minusDays(1);
            List<Map<String, Object>> rows = new ArrayList<>(); BigDecimal total = BigDecimal.ZERO;
            for (Request r : s.requests.values()) for (Decision dc : r.decisions()) {
                if (!dc.role().equals("FINANCE") || dc.date() == null || dc.date().isBefore(first) || dc.date().isAfter(last)) continue;
                if (!x.c().is("FINANCE") && !x.c().is("TRAINING")) continue;
                rows.add(map("id", link(r.requestId(), base(x) + "/approvals/" + r.requestId()), "course", courseTitle(s, r), "cost", r.cost(), "decision", dc.decision(), "date", String.valueOf(dc.date())));
                if (dc.decision().equals("APPROVED")) total = total.add(r.cost() == null ? BigDecimal.ZERO : r.cost());
            }
            String L = lang(x), period = first.getMonth().getDisplayName(java.time.format.TextStyle.FULL, locale(L)) + " " + first.getYear();
            String summary = rows.isEmpty() ? Msg.f(L, "Finance made no decision in {0}.", period) : Msg.f(L, "In {0} Finance made {1} decision(s); approved spend {2} €.", period, rows.size(), eur(total));
            Map<String, Object> d = map("period", period, "items", rows, "approvedSpend", total);
            d.put("_present", present(rows.isEmpty() ? List.of() : List.of(table(Msg.f(L, "Finance decisions in {0}", period), List.of(col("id", "Request", "link"), col("course", "Course", "text"), col("cost", "Cost", "eur"), col("decision", "Decision", "status"), col("date", "Date", "date")), rows, rows.size(), base(x) + "/history", "Open history")), List.of(src("History", base(x) + (x.c().is("FINANCE") ? "/history" : "/budget"))), List.of(ask("What is the budget status?"))));
            return ok(x, d, summary, List.of("history"));
        });
        g.add("get_cost_anomalies", "Paid requests whose cost is far above the course's usual price.", List.of("TRAINING", "FINANCE"), x -> {
            Snapshot s = x.s(); String b = base(x);
            List<Map<String, Object>> items = workflow.list(x.c(), "PENDING", null, null, 0, 100).items(); List<Map<String, Object>> rows = new ArrayList<>();
            for (var it : items) { Request r = s.requests.get(String.valueOf(it.get("id"))); if (r == null) continue; String an = anomaly(s, r, lang(x)); if (an != null) rows.add(map("id", link(r.requestId(), b + "/approvals/" + r.requestId()), "person", it.get("employeeName"), "course", courseTitle(s, r), "cost", r.cost(), "check", an)); }
            String summary = rows.isEmpty() ? Msg.t(lang(x), "anomaly.none", "No unusual cost found among pending requests.") : Msg.f(lang(x), "{0} pending request(s) have an unusual cost: {1}.", rows.size(), rows.stream().limit(3).map(m -> ((Map<?, ?>) m.get("id")).get("text") + " (" + m.get("check") + ")").collect(Collectors.joining("; ")));
            Map<String, Object> d = map("items", rows);
            d.put("_present", present(rows.isEmpty() ? List.of() : List.of(table("Unusual costs", List.of(col("id", "Request", "link"), col("person", "Person", "text"), col("course", "Course", "text"), col("cost", "Cost", "eur"), col("check", "Check", "text")), rows, rows.size(), b + "/approvals", "Open approvals")), List.of(src("Approvals", b + "/approvals")), List.of()));
            return ok(x, d, summary, List.of("approvals"));
        });
    }

    /** The employee compliance rate of one unit and its place in the ranking, the figure the ranking answer showed. */
    private String unitRate(ToolGateway.Ctx x, String bu, String lang) {
        var k = kpis.compute(x.vis(), new KpiService.Filter(null, null, null, null));
        @SuppressWarnings("unchecked") var comp = (Map<String, Object>) k.get("compliance");
        @SuppressWarnings("unchecked") List<Map<String, Object>> bus = new ArrayList<>((List<Map<String, Object>>) comp.get("byBusinessUnit"));
        bus.removeIf(m -> ((Map<?, ?>) m.get("employeeRate")).get("value") == null);
        bus.sort(Comparator.comparing((Map<String, Object> m) -> (BigDecimal) ((Map<?, ?>) m.get("employeeRate")).get("value")).thenComparing(m -> String.valueOf(m.get("businessUnit"))));
        for (int i = 0; i < bus.size(); i++) {
            if (!bu.equalsIgnoreCase(String.valueOf(bus.get(i).get("businessUnit")))) continue;
            Map<?, ?> r = (Map<?, ?>) bus.get(i).get("employeeRate");
            return Msg.f(lang, "{0} overall: employee compliance rate {1}% ({2} of {3} people), rank {4} of {5} from the lowest.", bus.get(i).get("businessUnit"), r.get("display"), r.get("numerator"), r.get("denominator"), i + 1, bus.size());
        }
        return Msg.f(lang, "{0} has no employee compliance rate (no obligations).", bu);
    }

    /** A short warning when a request costs far more than the course's usual price, or has no price to compare with. */
    static String anomaly(Snapshot s, Request r, String lang) {
        if (r.cost() == null || r.cost().signum() == 0) return null;
        Course c = r.courseId() == null ? null : s.courses.get(r.courseId());
        if (c == null || c.cost() == null || c.cost().signum() == 0) return r.certificationId() != null ? null : Msg.f(lang, "no list price to compare");
        if (r.cost().compareTo(c.cost().multiply(new BigDecimal("1.5"))) > 0) return Msg.f(lang, "cost {0} € vs usual {1} €", eur(r.cost()), eur(c.cost()));
        return null;
    }

    private static Map<String, Long> statusCounts(ComplianceResult cr, Set<UUID> ids) { Map<String, Long> m = new TreeMap<>(); for (UUID id : ids) { EmpStatus st = cr.byEmployee().get(id); if (st != null) m.merge(st.status(), 1L, Long::sum); } return m; }

    /** Related words so a goal such as "data engineering" also finds SQL, Python and similar courses. */
    private static final Map<String, List<String>> SYN = Map.ofEntries(
        Map.entry("data", List.of("sql", "python", "analytics", "database", "power", "excel")), Map.entry("engineering", List.of("cloud", "docker", "python")),
        Map.entry("cloud", List.of("aws", "azure", "docker", "kubernetes", "devops")), Map.entry("devops", List.of("docker", "kubernetes", "git", "cloud")),
        Map.entry("security", List.of("cyber", "risk", "compliance", "privacy")), Map.entry("cybersecurity", List.of("security", "cyber", "risk")),
        Map.entry("management", List.of("leadership", "project", "agile", "team")), Map.entry("leadership", List.of("management", "coaching", "team")),
        Map.entry("ai", List.of("machine", "learning", "python", "data")), Map.entry("analytics", List.of("data", "sql", "excel", "power")),
        Map.entry("developer", List.of("python", "java", "git", "docker")), Map.entry("programming", List.of("python", "java", "sql")),
        Map.entry("finance", List.of("excel", "accounting", "budget")), Map.entry("communication", List.of("presentation", "writing", "english")));
}
