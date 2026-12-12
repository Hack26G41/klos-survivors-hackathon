package com.klx.learninghub.ai;

import com.klx.learninghub.api.Views;
import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.ifcam.IfcamService;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;

/**
 * Typed, read-only tools (docs/architecture/mcp-tools.json). The REST controllers, the chat agents and the /mcp
 * endpoint all resolve scope through the same ScopeService and read the same ComplianceEngine / KpiService,
 * so an assistant answer can never exceed what the dashboards show to the same role.
 */
@Service
public class ToolGateway {
    public record ToolResult(LocalDate referenceDate, String availability, List<String> evidenceIds, Object data, String summary) {}
    record Tool(String name, String description, List<String> roles, Function<Ctx, ToolResult> fn) {}
    record Ctx(Caller c, Snapshot s, ComplianceResult cr, Set<UUID> vis, Map<String, Object> args) {
        int limit() { Object l = args.get("limit"); int v = l instanceof Number n ? n.intValue() : 10; if (v < 1 || v > 50) throw ApiException.bad("INVALID_INPUT", "limit must be 1..50"); return v; }
        String str(String k) { Object o = args.get(k); return o == null ? null : o.toString(); }
    }

    private final DataService data; private final ScopeService scope; private final ComplianceEngine engine; private final KpiService kpis;
    private final JdbcTemplate jdbc; private final IfcamService ifcam; private final AuditService audit;
    private final Map<String, Tool> tools = new LinkedHashMap<>();

    public ToolGateway(DataService data, ScopeService scope, ComplianceEngine engine, KpiService kpis, JdbcTemplate jdbc, IfcamService ifcam, AuditService audit, ExtraTools extra, CareerTools careerTools) {
        this.data = data; this.scope = scope; this.engine = engine; this.kpis = kpis; this.jdbc = jdbc; this.ifcam = ifcam; this.audit = audit;
        register();
        extra.register(this);
        careerTools.register(this);
    }

    void add(String name, String desc, List<String> roles, Function<Ctx, ToolResult> fn) { reg(name, desc, roles, fn); }
    private void reg(String name, String desc, List<String> roles, Function<Ctx, ToolResult> fn) { tools.put(name, new Tool(name, desc, roles, fn)); }

    static ToolResult ok(Ctx x, Object data, String summary, List<String> ev) { return new ToolResult(x.s().config.referenceDate(), "AVAILABLE", ev, data, summary); }

    private static String lang(Ctx x) { String l = x.str("lang"); return l == null ? "en" : l; }

    private List<Map<String, Object>> obls(Ctx x, java.util.function.Predicate<Obligation> p, Comparator<Obligation> cmp, int limit, List<String> ev) {
        List<Obligation> l = new ArrayList<>(x.cr().obligations().stream().filter(o -> x.vis().contains(o.employeeId())).filter(p).toList());
        l.sort(cmp);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Obligation o : l.stream().limit(limit).toList()) { out.add(Views.obligation(o, x.s())); ev.add("obligation:" + o.employeeId() + ":" + o.key()); }
        return out;
    }
    private static final Comparator<Obligation> BY_DEADLINE = Comparator.comparing((Obligation o) -> o.deadline() == null ? LocalDate.MAX : o.deadline()).thenComparing(Obligation::key);

    private void register() {
        reg("get_my_learning_profile", "Own learning dashboard.", List.of("EMPLOYEE"), x -> {
            EmpStatus st = x.cr().byEmployee().get(x.c().employeeId());
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("status", st == null ? "NOT_APPLICABLE" : st.status());
            d.put("compliant", st == null ? 0 : st.compliant()); d.put("atRisk", st == null ? 0 : st.atRisk()); d.put("nonCompliant", st == null ? 0 : st.nonCompliant());
            return ok(x, d, Msg.f(lang(x), "Your overall status is {0}: {1} obligations.", Text.label((String) d.get("status"), lang(x)), Text.counts(Map.of("COMPLIANT", (Number) d.get("compliant"), "AT_RISK", (Number) d.get("atRisk"), "NON_COMPLIANT", (Number) d.get("nonCompliant")), lang(x))), List.of("employee:" + x.c().employeeId()));
        });
        reg("get_my_pending_training", "Own incomplete mandatory training that is overdue or at risk, most urgent first.", List.of("EMPLOYEE"), x -> {
            List<String> ev = new ArrayList<>();
            var all = obls(x, o -> o.kind().equals("TRAINING") && !"COMPLETED".equals(o.trainingStatus()) && !o.compliance().equals(ComplianceEngine.COMPLIANT), BY_DEADLINE, 200, ev);
            all.sort(Comparator.comparing((Map<String, Object> m) -> ComplianceEngine.NON_COMPLIANT.equals(m.get("compliance")) ? 0 : 1).thenComparing(m -> String.valueOf(m.get("deadline"))));
            String L = lang(x);
            if (all.isEmpty()) return ok(x, all, Msg.t(L, "missing.none", "You have no overdue or at-risk mandatory training."), ev);
            Map<String, List<String>> overdueByDate = new LinkedHashMap<>(); List<String> atRisk = new ArrayList<>();
            for (var o : all) { if (ComplianceEngine.NON_COMPLIANT.equals(o.get("compliance"))) overdueByDate.computeIfAbsent(String.valueOf(o.get("deadline")), k -> new ArrayList<>()).add("“" + o.get("title") + "”"); else atRisk.add("\"" + o.get("title") + "\" (" + Msg.t(L, "missing.due", "due {0}", o.get("deadline")) + ")"); }
            List<String> parts = new ArrayList<>();
            int g = 0; for (var e : overdueByDate.entrySet()) { if (g++ == 3) { parts.add(Msg.f(L, "and {0} more overdue groups", overdueByDate.size() - 3)); break; } List<String> names = e.getValue(); parts.add(Msg.t(L, "missing.overdue_since", "{0} overdue since {1}", names.size(), e.getKey()) + " (" + String.join(", ", names.stream().limit(2).toList()) + (names.size() > 2 ? " " + Msg.t(L, "missing.more", "and {0} more", names.size() - 2) : "") + ")"); }
            if (!atRisk.isEmpty()) parts.add(Msg.count(L, atRisk.size(), "atrisk", "item at risk", "items at risk") + ": " + String.join(", ", atRisk.stream().limit(3).toList()) + Text.more(atRisk.size(), 3, L));
            return ok(x, all, Msg.t(L, "missing.head", "You have {0} to complete: {1}.", Msg.count(L, all.size(), "mandatory", "mandatory item", "mandatory items"), String.join("; ", parts)), ev);
        });
        reg("get_my_next_deadline", "Own next dated pending obligation.", List.of("EMPLOYEE"), x -> {
            LocalDate ref = x.s().config.referenceDate(); List<String> ev = new ArrayList<>();
            var l = obls(x, o -> !"COMPLETED".equals(o.trainingStatus()) && o.deadline() != null && !o.deadline().isBefore(ref), BY_DEADLINE, 1, ev);
            return ok(x, l, l.isEmpty() ? Msg.f(lang(x), "You have no upcoming dated deadline.") : Msg.f(lang(x), "Your next deadline is “{0}” on {1}.", l.get(0).get("title"), l.get(0).get("deadline")), ev);
        });
        reg("get_my_recommendations", "Own recommendations.", List.of("EMPLOYEE"), x -> {
            var l = x.s().assignments.stream().filter(a -> a.employeeId().equals(x.c().employeeId()) && a.type().equals("RECOMMENDED") && a.state().equals("ACTIVE")).limit(x.limit())
                    .map(a -> Map.<String, Object>of("id", a.id(), "courseId", a.courseId(), "title", x.s().courses.containsKey(a.courseId()) ? String.valueOf(x.s().courses.get(a.courseId()).title()) : a.courseId())).toList();
            return ok(x, l, Msg.f(lang(x), "You have {0} open recommendation(s).", l.size()), l.stream().map(m -> "assignment:" + m.get("id")).toList());
        });
        reg("get_my_compliance", "Own official compliance.", List.of("EMPLOYEE"), x -> {
            List<String> ev = new ArrayList<>(); EmpStatus st = x.cr().byEmployee().get(x.c().employeeId());
            var l = obls(x, o -> true, BY_DEADLINE, x.limit(), ev);
            String L = lang(x), status = st == null ? "NOT_APPLICABLE" : st.status();
            Map<String, Object> d = new LinkedHashMap<>(); d.put("status", status);
            d.put("compliant", st == null ? 0 : st.compliant()); d.put("atRisk", st == null ? 0 : st.atRisk()); d.put("nonCompliant", st == null ? 0 : st.nonCompliant());
            d.put("totalObligations", x.cr().byEmployeeObl().getOrDefault(x.c().employeeId(), List.of()).size()); d.put("obligations", l);
            return ok(x, d, st == null ? Msg.f(L, "Your official compliance status is {0}.", Text.label(status, L))
                    : Msg.f(L, "Your official compliance status is {0}. Obligations: {1} compliant, {2} at risk, {3} non-compliant.", Text.label(status, L), st.compliant(), st.atRisk(), st.nonCompliant()), ev);
        });
        reg("get_my_certifications", "Own certification records.", List.of("EMPLOYEE"), x -> {
            var l = x.s().certs.stream().filter(k -> k.employeeId().equals(x.c().employeeId())).limit(x.limit()).map(k -> Views.cert(k, x.s())).toList();
            return ok(x, l, Msg.f(lang(x), "You have {0} certification record(s).", l.size()), l.stream().map(m -> "certification:" + m.get("id")).toList());
        });
        reg("get_my_learning_path_progress", "Own assigned learning paths.", List.of("EMPLOYEE"), x -> {
            var l = x.s().pathAssignments.stream().filter(a -> a.employeeId().equals(x.c().employeeId())).limit(x.limit()).map(a -> {
                long mand = x.s().pathModules.stream().filter(m -> m.pathId().equals(a.pathId()) && m.mandatory()).count();
                long done = x.s().pathModules.stream().filter(m -> m.pathId().equals(a.pathId()) && m.mandatory() && x.s().activities.stream().anyMatch(y -> a.employeeId().equals(y.employeeId()) && m.courseId().equals(y.courseId()) && y.completed() && y.completionDate() != null && !y.completionDate().isAfter(x.s().config.referenceDate()))).count();
                Map<String, Object> m = new LinkedHashMap<>(); m.put("pathId", a.pathId()); m.put("completedMandatoryModules", done); m.put("mandatoryModules", mand); m.put("progress", mand == 0 ? null : Math.round(done * 10000.0 / mand) / 100.0);
                return m; }).toList();
            String L = lang(x);
            return ok(x, l, l.isEmpty() ? Msg.f(L, "You have no learning path assigned, so there is no progress to show.") : Msg.f(L, "Learning path {0} progress is {1}% ({2}/{3} mandatory modules).", l.get(0).get("pathId"), l.get(0).get("progress"), l.get(0).get("completedMandatoryModules"), l.get(0).get("mandatoryModules")), l.stream().map(m -> "path:" + m.get("pathId")).toList());
        });
        reg("get_team_compliance", "Direct-report compliance.", List.of("MANAGER"), x -> {
            Map<String, Long> counts = new TreeMap<>(); for (UUID id : x.vis()) { EmpStatus st = x.cr().byEmployee().get(id); if (st != null) counts.merge(st.status(), 1L, Long::sum); }
            return ok(x, counts, Msg.f(lang(x), "Your team has {0} active direct report(s): {1}.", x.vis().size(), Text.counts(counts, lang(x))), List.of("team:" + x.c().employeeId()));
        });
        reg("get_team_at_risk_employees", "Direct reports with At Risk employee status.", List.of("MANAGER"), x -> teamByStatus(x, ComplianceEngine.AT_RISK));
        reg("get_team_non_compliant_employees", "Direct reports with Non-Compliant employee status.", List.of("MANAGER"), x -> teamByStatus(x, ComplianceEngine.NON_COMPLIANT));
        reg("get_team_upcoming_deadlines", "Direct-report upcoming deadlines.", List.of("MANAGER"), x -> {
            LocalDate ref = x.s().config.referenceDate(); List<String> ev = new ArrayList<>();
            var l = obls(x, o -> !"COMPLETED".equals(o.trainingStatus()) && o.deadline() != null && !o.deadline().isBefore(ref), BY_DEADLINE, x.limit(), ev);
            String L = lang(x);
            List<String> parts = l.stream().limit(5).map(o -> Msg.f(L, "{0}: “{1}” due {2}", o.get("employeeName"), o.get("title"), o.get("deadline"))).toList();
            return ok(x, l, l.isEmpty() ? Msg.f(L, "Your team has no upcoming deadlines.") : Msg.f(L, "Your team has {0} upcoming deadline(s): {1}.", l.size(), String.join("; ", parts) + (l.size() > parts.size() ? ";" + Text.more(l.size(), parts.size(), L) : "")), ev);
        });
        reg("get_person_compliance", "Official compliance of one in-scope person.", List.of("MANAGER", "TRAINING"), x -> {
            UUID id; try { id = UUID.fromString(String.valueOf(x.str("employeeId"))); } catch (Exception e) { throw ApiException.bad("INVALID_INPUT", "employeeId is required"); }
            if (!x.vis().contains(id)) throw new ApiException(org.springframework.http.HttpStatus.NOT_FOUND, "RESOURCE_NOT_VISIBLE", "Person not visible");
            EmpStatus st = x.cr().byEmployee().get(id); List<String> ev = new ArrayList<>(); ev.add("employee:" + id);
            var l = x.cr().byEmployeeObl().getOrDefault(id, List.of()).stream().filter(o -> !"COMPLETED".equals(o.trainingStatus())).sorted(BY_DEADLINE).limit(x.limit()).map(o -> { ev.add("obligation:" + id + ":" + o.key()); return Views.obligation(o, x.s()); }).toList();
            String name = x.s().emp(id).name();
            Map<String, Object> d = new LinkedHashMap<>(); d.put("employeeId", id); d.put("name", name); d.put("status", st == null ? "NOT_APPLICABLE" : st.status());
            d.put("compliant", st == null ? 0 : st.compliant()); d.put("atRisk", st == null ? 0 : st.atRisk()); d.put("nonCompliant", st == null ? 0 : st.nonCompliant()); d.put("obligations", l);
            String L = lang(x);
            return ok(x, d, Msg.f(L, "{0} is {1} with {2} open obligation(s).", name, Text.label((String) d.get("status"), L), l.size()) + (l.isEmpty() ? "" : " " + String.join("; ", l.stream().limit(5).map(o -> Msg.f(L, "“{0}” due {1}", o.get("title"), o.get("deadline"))).toList()) + "."), ev);
        });
        reg("get_company_compliance", "Company compliance as of configured reference date.", List.of("TRAINING"), x -> {
            var k = kpis.compute(x.vis(), new KpiService.Filter(null, null, null, null));
            @SuppressWarnings("unchecked") var comp = (Map<String, Object>) k.get("compliance");
            return ok(x, comp, Msg.f(lang(x), "Company employee compliance rate (compliant including at risk) is {0}% and the obligation rate {1}%.", ((Map<?, ?>) comp.get("employeeRate")).get("display"), ((Map<?, ?>) comp.get("obligationRate")).get("display")), List.of("kpi:rev" + x.s().config.revision()));
        });
        reg("get_compliance_by_business_unit", "Company compliance by current primary BU and Unknown.", List.of("TRAINING"), x -> {
            var k = kpis.compute(x.vis(), new KpiService.Filter(null, null, null, null));
            @SuppressWarnings("unchecked") var comp = (Map<String, Object>) k.get("compliance");
            return ok(x, comp.get("byBusinessUnit"), Msg.f(lang(x), "Compliance by business unit is listed with numerators and denominators; unknown business units appear in an explicit Unknown bucket."), List.of("kpi:rev" + x.s().config.revision()));
        });
        reg("get_overdue_obligations", "Overdue obligations within authorized company scope.", List.of("TRAINING"), x -> {
            List<String> ev = new ArrayList<>(); long total = x.cr().obligations().stream().filter(o -> o.compliance().equals(ComplianceEngine.NON_COMPLIANT)).count();
            var l = obls(x, o -> o.compliance().equals(ComplianceEngine.NON_COMPLIANT), BY_DEADLINE, x.limit(), ev);
            return ok(x, Map.of("total", total, "items", l), Msg.f(lang(x), "There are {0} overdue (Non-Compliant) obligations company-wide; the {1} earliest are listed.", total, l.size()), ev);
        });
        reg("get_training_kpis", "Authorized defined KPIs and coverage.", List.of("MANAGER", "TRAINING"), x -> kpiTool(x, k -> k));
        reg("get_training_hours", "Authorized total and average observed hours.", List.of("MANAGER", "TRAINING"), x -> kpiTool(x, k -> Map.of("totalHours", k.get("totalHours"), "averageHours", k.get("averageHours"))));
        reg("get_training_request_statistics", "Authorized request and implementation metrics.", List.of("MANAGER", "TRAINING"), x -> kpiTool(x, k -> Map.of("trainingRequests", k.get("trainingRequests"), "approvedRequests", k.get("approvedRequests"), "implementedTrainings", k.get("implementedTrainings"), "implementationRate", k.get("implementationRate"))));
        reg("search_training_catalogue", "Search active authorized catalogue.", List.of("EMPLOYEE", "MANAGER", "TRAINING"), x -> {
            String q = x.str("query") == null ? "" : x.str("query").strip();
            var all = CatalogueSearch.rank(x.s().courses.values().stream().filter(Course::orderable).toList(), q);
            var l = all.stream().limit(x.limit()).map(Views::course).toList();
            String summary;
            if (q.isEmpty()) summary = Msg.f(lang(x), "Found {0} active course(s).", all.size());
            else if (all.isEmpty()) summary = Msg.f(lang(x), "No active course matches “{0}”. The closest ones: {1}.", q, ExtraTools.closest(x.s(), q).stream().map(c -> "“" + c.title() + "”").collect(java.util.stream.Collectors.joining(", ")));
            else {
                List<String> names = all.stream().limit(5).map(c -> "“" + c.title() + "”").toList();
                summary = Msg.f(lang(x), "Found {0} active course(s) matching “{1}”: {2}.", all.size(), q, String.join(", ", names) + Text.more(all.size(), 5, lang(x)));
            }
            return ok(x, l, summary, l.stream().map(m -> "course:" + m.get("id")).toList());
        });
        reg("get_course_details", "Read one authorized active course.", List.of("EMPLOYEE", "MANAGER", "TRAINING"), x -> {
            Course c = x.str("courseId") == null ? null : x.s().courses.get(x.str("courseId"));
            if (c == null || !c.orderable()) throw new ApiException(org.springframework.http.HttpStatus.NOT_FOUND, "RESOURCE_NOT_VISIBLE", "Course not visible");
            return ok(x, Views.course(c), Msg.f(lang(x), "Course {0}: {1}.", c.courseId(), c.title()), List.of("course:" + c.courseId()));
        });
        reg("get_ifcam_change_summary", "Read latest or supplied synchronization summary.", List.of("TRAINING"), x -> {
            var ids = x.str("runId") != null ? List.of(UUID.fromString(x.str("runId"))) : jdbc.queryForList("select id from ifcam_run order by created_at desc limit 1", UUID.class);
            if (ids.isEmpty()) return new ToolResult(x.s().config.referenceDate(), "UNAVAILABLE", List.of(), null, Msg.f(lang(x), "No IFCAM synchronization has run yet."));
            var m = ifcam.summary(ids.get(0), false);
            return ok(x, m, Msg.f(lang(x), "Latest IFCAM run produced {0} rows: {1} added, {2} modified, {3} removed.", m.get("rows"), m.get("added"), m.get("modified"), m.get("removed")), List.of("ifcam_run:" + ids.get(0)));
        });
        reg("get_ifcam_change_report", "Read scoped field-level report.", List.of("TRAINING"), x -> {
            var ids = x.str("runId") != null ? List.of(UUID.fromString(x.str("runId"))) : jdbc.queryForList("select id from ifcam_run order by created_at desc limit 1", UUID.class);
            if (ids.isEmpty()) return new ToolResult(x.s().config.referenceDate(), "UNAVAILABLE", List.of(), null, Msg.f(lang(x), "No IFCAM synchronization has run yet."));
            var p = ifcam.changes(ids.get(0), null, null, null, 0, Math.min(x.limit(), 50));
            return ok(x, p, Msg.f(lang(x), "The change report has {0} change row(s).", p.total()), List.of("ifcam_run:" + ids.get(0)));
        });
        reg("get_import_diagnostics", "Read typed import diagnostics.", List.of("TRAINING"), x -> {
            var l = jdbc.queryForList("select code, severity, count(*) as count from import_diagnostic group by code, severity order by count desc limit ?", x.limit());
            return ok(x, l, Msg.f(lang(x), "Import diagnostics grouped by code are listed."), List.of("diagnostics"));
        });
        reg("get_authorized_audit_events", "Read authorized and minimized audit events.", List.of("TRAINING"), x -> {
            var l = jdbc.queryForList("select id, at, actor_role as \"actorRole\", action, entity_type as \"entityType\", entity_id as \"entityId\", outcome from audit_event order by id desc limit ?", x.limit());
            return ok(x, l, Msg.f(lang(x), "Latest {0} audit events (minimized).", l.size()), List.of("audit"));
        });
        reg("get_business_configuration", "Read approved business configuration projection.", List.of("TRAINING"), x -> {
            Config c = x.s().config;
            Map<String, Object> m = new LinkedHashMap<>(); m.put("revision", c.revision()); m.put("referenceDate", c.referenceDate()); m.put("shortHours", c.shortHours());
            m.put("warningShortDays", c.warnShort()); m.put("warningLongDays", c.warnLong()); m.put("warningCertDays", c.warnCert());
            return ok(x, m, Msg.f(lang(x), "Active configuration revision {0} with reference date {1}.", c.revision(), c.referenceDate()), List.of("configuration:" + c.revision()));
        });
    }

    /** Direct reports with the given employee status, each with their overdue obligations. The count is the true total, not the page size. */
    private ToolResult teamByStatus(Ctx x, String status) {
        List<Map<String, Object>> all = new ArrayList<>(); List<String> ev = new ArrayList<>();
        for (UUID id : x.vis()) {
            EmpStatus st = x.cr().byEmployee().get(id);
            if (st == null || !st.status().equals(status)) continue;
            Map<String, Object> m = new LinkedHashMap<>(Views.emp(x.s().emp(id), st));
            List<Map<String, Object>> o = x.cr().byEmployeeObl().getOrDefault(id, List.of()).stream()
                    .filter(y -> !y.compliance().equals(ComplianceEngine.COMPLIANT) && !"COMPLETED".equals(y.trainingStatus()))
                    .sorted(BY_DEADLINE).map(y -> Views.obligation(y, x.s())).toList();
            m.put("obligations", o);
            all.add(m); ev.add("employee:" + id);
        }
        all.sort(Comparator.comparing(m -> String.valueOf(m.get("name")), String.CASE_INSENSITIVE_ORDER));
        int shown = Math.min(all.size(), Math.min(x.limit(), 5));
        String L = lang(x); boolean overdue = status.equals(ComplianceEngine.NON_COMPLIANT);
        if (all.isEmpty()) return ok(x, all, Msg.f(L, "None of your {0} active direct reports is {1}.", x.vis().size(), Text.label(status, L)), ev);
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < shown; i++) {
            var m = all.get(i); @SuppressWarnings("unchecked") var obl = (List<Map<String, Object>>) m.get("obligations");
            parts.add(obl.isEmpty() ? Msg.f(L, "{0} ({1} item(s))", m.get("name"), 0)
                    : Msg.f(L, "{0} ({1} item(s), earliest “{2}” due {3})", m.get("name"), obl.size(), obl.get(0).get("title"), obl.get(0).get("deadline")));
        }
        // With a table under the answer (the caller reads more rows than a sentence names), a long list is a count; the text-only chat still names people.
        String list = all.size() > 3 && x.limit() > 5 ? Msg.f(L, "see the list below") : String.join("; ", parts);
        return ok(x, all, Msg.f(L, overdue ? "{0} of your {1} active direct reports are non-compliant (overdue mandatory items): {2}." : "{0} of your {1} active direct reports are at risk (items due soon): {2}.", all.size(), x.vis().size(), list), ev);
    }

    private ToolResult kpiTool(Ctx x, Function<Map<String, Object>, Object> shape) {
        LocalDate from = x.str("from") == null ? null : LocalDate.parse(x.str("from")), to = x.str("to") == null ? null : LocalDate.parse(x.str("to"));
        var k = kpis.compute(x.vis(), new KpiService.Filter(from, to, null, null));
        @SuppressWarnings("unchecked") var emp = (Map<String, Object>) ((Map<String, Object>) k.get("compliance")).get("employeeRate");
        return ok(x, shape.apply(k), Msg.f(lang(x), "KPIs for {0} in-scope people: requests {1}, implementation rate {2}%, total observed hours {3}, employee compliance rate {4}%.", x.vis().size(), k.get("trainingRequests"), ((Map<?, ?>) k.get("implementationRate")).get("display"), ((Map<?, ?>) k.get("totalHours")).get("value"), emp.get("display")), List.of("kpi:rev" + x.s().config.revision()));
    }

    public List<Map<String, Object>> list(Caller c) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Tool t : tools.values()) if (t.roles().contains(c.role())) out.add(Map.of("name", t.name(), "description", t.description(), "inputSchema", Map.of("type", "object", "properties", Map.of("limit", Map.of("type", "integer"), "query", Map.of("type", "string"), "courseId", Map.of("type", "string")), "additionalProperties", false)));
        return out;
    }

    /** Invocation derives person, role and scope exclusively from the verified Caller; unknown or non-permitted tools are rejected. */
    /** Whether a tool would have anything to show: used to decide which questions to suggest. Same role and scope rules, nothing returned. */
    boolean hasData(Caller c, String name, Map<String, Object> args) {
        Tool t = tools.get(name);
        if (t == null || !t.roles().contains(c.role())) return false;
        try {
            Snapshot s = data.get();
            ToolResult r = t.fn().apply(new Ctx(c, s, engine.compute(s), scope.activeVisible(c), args));
            if (!"AVAILABLE".equals(r.availability()) || r.data() == null) return false;
            if (r.data() instanceof List<?> l) return !l.isEmpty();
            return !(r.data() instanceof Map<?, ?> m && m.get("items") instanceof List<?> items && items.isEmpty());
        } catch (ApiException e) { return false; }
    }

    public ToolResult call(Caller c, String name, Map<String, Object> args) {
        Tool t = tools.get(name);
        if (t == null) throw ApiException.invalid("UNKNOWN_TOOL", "Unknown tool");
        long t0 = System.currentTimeMillis(); String callId = UUID.randomUUID().toString();
        if (!t.roles().contains(c.role())) { audit.record(c, "TOOL_DENIED", "tool", name, "DENIED", null, Map.of("callId", callId), null); throw ApiException.forbidden(); }
        Map<String, Object> a = args == null ? Map.of() : args;
        for (String k : a.keySet()) if (!List.of("limit", "page", "query", "courseId", "from", "to", "runId", "importId", "employeeId", "lang", "requestId", "bu", "date", "month", "days", "over").contains(k)) throw ApiException.bad("INVALID_INPUT", "Unknown argument " + k);
        Snapshot s = data.get();
        try {
            ToolResult r = t.fn().apply(new Ctx(c, s, engine.compute(s), scope.activeVisible(c), a));
            audit.record(c, "TOOL_INVOKED", "tool", name, "OK", null, Map.of("callId", callId, "durationMs", System.currentTimeMillis() - t0, "evidence", r.evidenceIds().size()), null);
            return r;
        } catch (ApiException e) { audit.record(c, "TOOL_INVOKED", "tool", name, "FAILED", null, Map.of("callId", callId, "code", e.code), null); throw e; }
    }
}
