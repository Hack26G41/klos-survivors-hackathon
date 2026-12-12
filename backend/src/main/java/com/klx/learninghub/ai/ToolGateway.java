package com.klx.learninghub.ai;

import com.klx.learninghub.api.Views;
import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.ifcam.IfcamService;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Typed, read-only tools (docs/architecture/mcp-tools.json). The REST controllers, the chat agents and the /mcp
 * endpoint all resolve scope through the same ScopeService and read the same ComplianceEngine / KpiService,
 * so an assistant answer can never exceed what the dashboards show to the same role.
 */
@Service
public class ToolGateway {
    public record ToolResult(LocalDate referenceDate, String availability, List<String> evidenceIds, Object data,
                             String summary, Integer total) {
        public ToolResult(LocalDate referenceDate, String availability, List<String> evidenceIds, Object data, String summary) {
            this(referenceDate, availability, evidenceIds, data, summary, null);
        }
    }
    record Tool(String name, String description, List<String> roles, Function<Ctx, ToolResult> fn) {}
    record Ctx(Caller c, Snapshot s, ComplianceResult cr, Set<UUID> vis, Map<String, Object> args) {
        int limit() { Object l = args.get("limit"); int v = l instanceof Number n ? n.intValue() : 10; if (v < 1 || v > 50) throw ApiException.bad("INVALID_INPUT", "limit must be 1..50"); return v; }
        String str(String k) { Object o = args.get(k); return o == null ? null : o.toString(); }
    }

    private final DataService data; private final ScopeService scope; private final ComplianceEngine engine; private final KpiService kpis;
    private final JdbcTemplate jdbc; private final IfcamService ifcam; private final AuditService audit;
    private final Map<String, Tool> tools = new LinkedHashMap<>();

    public ToolGateway(DataService data, ScopeService scope, ComplianceEngine engine, KpiService kpis, JdbcTemplate jdbc, IfcamService ifcam, AuditService audit) {
        this.data = data; this.scope = scope; this.engine = engine; this.kpis = kpis; this.jdbc = jdbc; this.ifcam = ifcam; this.audit = audit;
        register();
    }

    private void reg(String name, String desc, List<String> roles, Function<Ctx, ToolResult> fn) { tools.put(name, new Tool(name, desc, roles, fn)); }

    private static ToolResult ok(Ctx x, Object data, String summary, List<String> ev) { return new ToolResult(x.s().config.referenceDate(), "AVAILABLE", ev, data, summary); }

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
            return ok(x, d, "Your overall status is " + d.get("status") + " with " + d.get("compliant") + " compliant, " + d.get("atRisk") + " at risk and " + d.get("nonCompliant") + " non-compliant obligations.", List.of("employee:" + x.c().employeeId()));
        });
        reg("get_my_pending_training", "Own incomplete mandatory training. Set query to at_risk for training in the official deadline warning window.", List.of("EMPLOYEE"), x -> {
            if ("at_risk".equalsIgnoreCase(x.str("query"))) return atRiskTraining(x);
            List<String> ev = new ArrayList<>();
            var l = obls(x, o -> o.kind().equals("TRAINING") && !"COMPLETED".equals(o.trainingStatus()), BY_DEADLINE, x.limit(), ev);
            if (l.isEmpty()) return ok(x, l, "You have no pending mandatory training.", ev);

            String pending = l.stream().map(row -> {
                String title = "\"" + row.get("title") + "\"";
                return row.get("deadline") == null ? title : title + " (due " + row.get("deadline") + ")";
            }).collect(Collectors.joining(", "));
            return ok(x, l, "Your pending mandatory training includes " + pending + ".", ev);
        });
        reg("get_my_next_deadline", "Own next dated pending obligation.", List.of("EMPLOYEE"), x -> {
            LocalDate ref = x.s().config.referenceDate(); List<String> ev = new ArrayList<>();
            var l = obls(x, o -> !"COMPLETED".equals(o.trainingStatus()) && o.deadline() != null && !o.deadline().isBefore(ref), BY_DEADLINE, 1, ev);
            return ok(x, l, l.isEmpty() ? "You have no upcoming dated deadline." : "Your next deadline is \"" + l.get(0).get("title") + "\" on " + l.get(0).get("deadline") + ".", ev);
        });
        reg("get_my_recommendations", "Own recommendations.", List.of("EMPLOYEE"), x -> {
            var l = x.s().assignments.stream().filter(a -> a.employeeId().equals(x.c().employeeId()) && a.type().equals("RECOMMENDED") && a.state().equals("ACTIVE")).limit(x.limit())
                    .map(a -> Map.<String, Object>of("id", a.id(), "courseId", a.courseId(), "title", x.s().courses.containsKey(a.courseId()) ? String.valueOf(x.s().courses.get(a.courseId()).title()) : a.courseId())).toList();
            return ok(x, l, "You have " + l.size() + " open recommendation(s).", l.stream().map(m -> "assignment:" + m.get("id")).toList());
        });
        reg("get_my_compliance", "Own official compliance.", List.of("EMPLOYEE"), x -> {
            List<String> ev = new ArrayList<>(); EmpStatus st = x.cr().byEmployee().get(x.c().employeeId());
            var l = obls(x, o -> true, BY_DEADLINE, x.limit(), ev);
            return ok(x, Map.of("status", st == null ? "NOT_APPLICABLE" : st.status(), "obligations", l), "Your official compliance status is " + (st == null ? "NOT_APPLICABLE" : st.status()) + ".", ev);
        });
        reg("get_my_certifications", "Own certification records. Set query to at_risk for certifications in the official expiry warning window.", List.of("EMPLOYEE"), x -> {
            if ("at_risk".equalsIgnoreCase(x.str("query"))) return atRiskCertifications(x);
            var l = x.s().certs.stream().filter(k -> k.employeeId().equals(x.c().employeeId())).limit(x.limit()).map(k -> Views.cert(k, x.s())).toList();
            return ok(x, l, "You have " + l.size() + " certification record(s).", l.stream().map(m -> "certification:" + m.get("id")).toList());
        });
        reg("get_my_learning_path_progress", "Own assigned learning paths.", List.of("EMPLOYEE"), x -> {
            var l = x.s().pathAssignments.stream().filter(a -> a.employeeId().equals(x.c().employeeId())).limit(x.limit()).map(a -> {
                long mand = x.s().pathModules.stream().filter(m -> m.pathId().equals(a.pathId()) && m.mandatory()).count();
                long done = x.s().pathModules.stream().filter(m -> m.pathId().equals(a.pathId()) && m.mandatory() && x.s().activities.stream().anyMatch(y -> a.employeeId().equals(y.employeeId()) && m.courseId().equals(y.courseId()) && y.completed() && y.completionDate() != null && !y.completionDate().isAfter(x.s().config.referenceDate()))).count();
                Map<String, Object> m = new LinkedHashMap<>(); m.put("pathId", a.pathId()); m.put("completedMandatoryModules", done); m.put("mandatoryModules", mand); m.put("progress", mand == 0 ? null : Math.round(done * 10000.0 / mand) / 100.0);
                return m; }).toList();
            return ok(x, l, l.isEmpty() ? "You have no learning path assigned." : "Learning path " + l.get(0).get("pathId") + " progress is " + l.get(0).get("progress") + "% (" + l.get(0).get("completedMandatoryModules") + "/" + l.get(0).get("mandatoryModules") + " mandatory modules).", l.stream().map(m -> "path:" + m.get("pathId")).toList());
        });
        reg("get_team_compliance", "Direct-report compliance.", List.of("MANAGER"), x -> {
            Map<String, Long> counts = new TreeMap<>(); for (UUID id : x.vis()) { EmpStatus st = x.cr().byEmployee().get(id); if (st != null) counts.merge(st.status(), 1L, Long::sum); }
            return ok(x, counts, "Your " + x.vis().size() + " direct report(s) by employee status: " + counts + ".", List.of("team:" + x.c().employeeId()));
        });
        reg("get_team_at_risk_employees", "Direct reports with At Risk employee status.", List.of("MANAGER"), x -> teamByStatus(x, ComplianceEngine.AT_RISK));
        reg("get_team_non_compliant_employees", "Direct reports with Non-Compliant employee status.", List.of("MANAGER"), x -> teamByStatus(x, ComplianceEngine.NON_COMPLIANT));
        reg("get_team_upcoming_deadlines", "Direct-report upcoming deadlines.", List.of("MANAGER"), x -> {
            LocalDate ref = x.s().config.referenceDate(); List<String> ev = new ArrayList<>();
            var l = obls(x, o -> !"COMPLETED".equals(o.trainingStatus()) && o.deadline() != null && !o.deadline().isBefore(ref), BY_DEADLINE, x.limit(), ev);
            return ok(x, l, "There are " + l.size() + " upcoming deadline(s) for your team.", ev);
        });
        reg("get_company_compliance", "Company compliance as of configured reference date.", List.of("TRAINING"), x -> {
            var k = kpis.compute(x.vis(), new KpiService.Filter(null, null, null, null));
            @SuppressWarnings("unchecked") var comp = (Map<String, Object>) k.get("compliance");
            return ok(x, comp, "Company employee compliance rate is " + ((Map<?, ?>) comp.get("employeeRate")).get("display") + "% and obligation compliance rate " + ((Map<?, ?>) comp.get("obligationRate")).get("display") + "%.", List.of("kpi:rev" + x.s().config.revision()));
        });
        reg("get_compliance_by_business_unit", "Company compliance by current primary BU and Unknown.", List.of("TRAINING"), x -> {
            var k = kpis.compute(x.vis(), new KpiService.Filter(null, null, null, null));
            @SuppressWarnings("unchecked") var comp = (Map<String, Object>) k.get("compliance");
            return ok(x, comp.get("byBusinessUnit"), "Compliance by business unit is listed with numerators and denominators; unknown business units appear in an explicit Unknown bucket.", List.of("kpi:rev" + x.s().config.revision()));
        });
        reg("get_overdue_obligations", "Overdue obligations within authorized company scope.", List.of("TRAINING"), x -> {
            List<String> ev = new ArrayList<>(); long total = x.cr().obligations().stream().filter(o -> o.compliance().equals(ComplianceEngine.NON_COMPLIANT)).count();
            var l = obls(x, o -> o.compliance().equals(ComplianceEngine.NON_COMPLIANT), BY_DEADLINE, x.limit(), ev);
            return ok(x, Map.of("total", total, "items", l), "There are " + total + " overdue (Non-Compliant) obligations company-wide; the " + l.size() + " earliest are listed.", ev);
        });
        reg("get_training_kpis", "Authorized defined KPIs and coverage.", List.of("MANAGER", "TRAINING"), x -> kpiTool(x, k -> k));
        reg("get_training_hours", "Authorized total and average observed hours.", List.of("MANAGER", "TRAINING"), x -> kpiTool(x, k -> Map.of("totalHours", k.get("totalHours"), "averageHours", k.get("averageHours"))));
        reg("get_training_request_statistics", "Authorized request and implementation metrics.", List.of("MANAGER", "TRAINING"), x -> kpiTool(x, k -> Map.of("trainingRequests", k.get("trainingRequests"), "approvedRequests", k.get("approvedRequests"), "implementedTrainings", k.get("implementedTrainings"), "implementationRate", k.get("implementationRate"))));
        reg("search_training_catalogue", "Search active catalogue courses by title, topic or course ID for skill development suggestions.",
                List.of("EMPLOYEE", "MANAGER", "TRAINING"), this::searchCatalogue);
        reg("search_paid_training_catalogue",
                "List or count active paid courses with a known positive price in EUR. The optional query filters by topic.",
                List.of("EMPLOYEE", "MANAGER", "TRAINING"), this::paidCatalogue);
        reg("get_course_details", "Read one authorized active course.", List.of("EMPLOYEE", "MANAGER", "TRAINING"), x -> {
            Course c = x.str("courseId") == null ? null : x.s().courses.get(x.str("courseId"));
            if (c == null || !c.active()) throw new ApiException(org.springframework.http.HttpStatus.NOT_FOUND, "RESOURCE_NOT_VISIBLE", "Course not visible");
            return ok(x, Views.course(c), "Course " + c.courseId() + ": " + c.title() + ".", List.of("course:" + c.courseId()));
        });
        reg("get_ifcam_change_summary", "Read latest or supplied synchronization summary.", List.of("TRAINING"), x -> {
            var ids = x.str("runId") != null ? List.of(UUID.fromString(x.str("runId"))) : jdbc.queryForList("select id from ifcam_run order by created_at desc limit 1", UUID.class);
            if (ids.isEmpty()) return new ToolResult(x.s().config.referenceDate(), "UNAVAILABLE", List.of(), null, "No IFCAM synchronization has run yet.");
            var m = ifcam.summary(ids.get(0), false);
            return ok(x, m, "Latest IFCAM run produced " + m.get("rows") + " rows: " + m.get("added") + " added, " + m.get("modified") + " modified, " + m.get("removed") + " removed.", List.of("ifcam_run:" + ids.get(0)));
        });
        reg("get_ifcam_change_report", "Read scoped field-level report.", List.of("TRAINING"), x -> {
            var ids = x.str("runId") != null ? List.of(UUID.fromString(x.str("runId"))) : jdbc.queryForList("select id from ifcam_run order by created_at desc limit 1", UUID.class);
            if (ids.isEmpty()) return new ToolResult(x.s().config.referenceDate(), "UNAVAILABLE", List.of(), null, "No IFCAM synchronization has run yet.");
            var p = ifcam.changes(ids.get(0), null, null, null, 0, Math.min(x.limit(), 50));
            return ok(x, p, "The change report has " + p.total() + " change row(s).", List.of("ifcam_run:" + ids.get(0)));
        });
        reg("get_import_diagnostics", "Read typed import diagnostics.", List.of("TRAINING"), x -> {
            var l = jdbc.queryForList("select code, severity, count(*) as count from import_diagnostic group by code, severity order by count desc limit ?", x.limit());
            return ok(x, l, "Import diagnostics grouped by code are listed.", List.of("diagnostics"));
        });
        reg("get_authorized_audit_events", "Read authorized and minimized audit events.", List.of("TRAINING"), x -> {
            var l = jdbc.queryForList("select id, at, actor_role as \"actorRole\", action, entity_type as \"entityType\", entity_id as \"entityId\", outcome from audit_event order by id desc limit ?", x.limit());
            return ok(x, l, "Latest " + l.size() + " audit events (minimized).", List.of("audit"));
        });
        reg("get_business_configuration", "Read approved business configuration projection.", List.of("TRAINING"), x -> {
            Config c = x.s().config;
            Map<String, Object> m = new LinkedHashMap<>(); m.put("revision", c.revision()); m.put("referenceDate", c.referenceDate()); m.put("shortHours", c.shortHours());
            m.put("warningShortDays", c.warnShort()); m.put("warningLongDays", c.warnLong()); m.put("warningCertDays", c.warnCert());
            return ok(x, m, "Active configuration revision " + c.revision() + " with reference date " + c.referenceDate() + ".", List.of("configuration:" + c.revision()));
        });
    }

    private ToolResult searchCatalogue(Ctx x) {
        var matches = CatalogueSearch.matches(x.s().courses.values().stream(),
                new CatalogueSearch.Query(x.str("query"), x.str("price"),
                        x.args().get("maxHours") instanceof Number number ? new BigDecimal(number.toString()) : null,
                        Boolean.TRUE.equals(x.args().get("hoursExclusive"))));
        var shown = matches.stream().limit(x.limit()).map(Views::course).toList();
        int total = matches.size();
        String summary = switch (total) {
            case 0 -> "I found no active courses matching that topic.";
            case 1 -> "I found one matching course in the catalogue.";
            default -> "I found " + total + " matching courses in the catalogue."
                    + (shown.size() < total ? " Here are " + shown.size() + " to start." : "");
        };
        return new ToolResult(x.s().config.referenceDate(), "AVAILABLE",
                shown.stream().map(course -> "course:" + course.get("id")).toList(), shown, summary, total);
    }

    boolean hasActiveCourseTitle(Caller caller, String title) {
        caller.require("EMPLOYEE", "MANAGER", "TRAINING");
        String normalized = CatalogueSearch.normalize(title);
        return !normalized.isEmpty() && data.get().courses.values().stream().filter(Course::active)
                .anyMatch(course -> CatalogueSearch.normalize(course.title()).equals(normalized));
    }

    private Stream<Course> matchingActiveCourses(Ctx x) {
        String query = Objects.toString(x.str("query"), "").strip().toLowerCase(Locale.ROOT);
        return x.s().courses.values().stream()
                .filter(Course::active)
                .filter(c -> query.isEmpty()
                        || c.courseId().equalsIgnoreCase(query)
                        || Objects.toString(c.title(), "").toLowerCase(Locale.ROOT).contains(query)
                        || Objects.toString(c.category(), "").toLowerCase(Locale.ROOT).contains(query));
    }

    private ToolResult paidCatalogue(Ctx x) {
        int limit = x.limit();
        List<Course> matches = matchingActiveCourses(x)
                .filter(course -> course.cost() != null && course.cost().signum() > 0)
                .toList();
        if (matches.isEmpty()) {
            return ok(x, Map.of("total", 0, "items", List.of()), "No active paid courses found.", List.of());
        }

        List<Course> shown = matches.subList(0, Math.min(matches.size(), limit));
        var records = shown.stream().map(Views::course).toList();
        var evidence = shown.stream().map(course -> "course:" + course.courseId()).toList();
        String details = shown.stream()
                .map(course -> "\"" + Objects.toString(course.title(), course.courseId()) + "\" (EUR "
                        + course.cost().stripTrailingZeros().toPlainString() + ")")
                .collect(Collectors.joining(", "));
        String courseLabel = matches.size() == 1 ? "course" : "courses";
        String summary = "Found " + matches.size() + " active paid " + courseLabel + ". ";
        if (matches.size() > shown.size()) summary += "Showing the first " + shown.size() + ". ";
        return ok(x, Map.of("total", matches.size(), "items", records), summary + details + ".", evidence);
    }

    private List<Obligation> ownAtRiskObligations(Ctx x, String kind) {
        return x.cr().byEmployeeObl().getOrDefault(x.c().employeeId(), List.of()).stream()
                .filter(o -> kind.equals(o.kind()) && ComplianceEngine.AT_RISK.equals(o.compliance()))
                .sorted(BY_DEADLINE)
                .toList();
    }

    private ToolResult atRiskTraining(Ctx x) {
        int limit = x.limit();
        List<Obligation> atRisk = ownAtRiskObligations(x, "TRAINING");
        if (atRisk.isEmpty()) return ok(x, List.of(), "You have no mandatory training at risk.", List.of());

        List<Obligation> shown = atRisk.subList(0, Math.min(atRisk.size(), limit));
        var records = shown.stream()
                .map(o -> Map.of("id", o.refId(), "title", o.title(), "deadline", o.deadline().toString()))
                .toList();
        List<String> evidence = shown.stream().map(o -> "obligation:" + o.employeeId() + ":" + o.key()).toList();
        String details = shown.stream()
                .map(o -> "\"" + o.title() + "\" (due " + o.deadline() + ")")
                .collect(Collectors.joining(", "));
        String courses = atRisk.size() == 1 ? "course" : "courses";
        String prefix = "You have " + atRisk.size() + " mandatory training " + courses + " at risk";
        String summary = atRisk.size() > shown.size()
                ? prefix + ". The earliest deadlines are for " + details + "."
                : prefix + ": " + details + ".";
        return ok(x, records, summary, evidence);
    }

    private ToolResult atRiskCertifications(Ctx x) {
        int limit = x.limit();
        List<Obligation> atRisk = ownAtRiskObligations(x, "CERTIFICATION");
        if (atRisk.isEmpty()) return ok(x, List.of(), "You have no certifications at risk.", List.of());

        List<Obligation> shown = atRisk.subList(0, Math.min(atRisk.size(), limit));
        var records = shown.stream()
                .map(o -> Map.of("id", o.refId(), "name", o.title(), "expirationDate", o.deadline().toString()))
                .toList();
        List<String> evidence = shown.stream().map(o -> "certification:" + o.refId()).toList();
        String details = shown.stream()
                .map(o -> "\"" + o.title() + "\" (expires " + o.deadline() + ")")
                .collect(Collectors.joining(", "));
        String summary = atRisk.size() > shown.size()
                ? "You have " + atRisk.size() + " certifications at risk. The earliest expiry dates are for " + details + "."
                : "Your at-risk certifications: " + details + ".";
        return ok(x, records, summary, evidence);
    }

    private ToolResult teamByStatus(Ctx x, String status) {
        List<Map<String, Object>> l = new ArrayList<>(); List<String> ev = new ArrayList<>();
        for (UUID id : x.vis()) { EmpStatus st = x.cr().byEmployee().get(id); if (st != null && st.status().equals(status)) { l.add(Views.emp(x.s().emp(id), st)); ev.add("employee:" + id); } if (l.size() >= x.limit()) break; }
        return ok(x, l, l.size() + " direct report(s) are " + status + ".", ev);
    }

    private ToolResult kpiTool(Ctx x, Function<Map<String, Object>, Object> shape) {
        LocalDate from = x.str("from") == null ? null : LocalDate.parse(x.str("from")), to = x.str("to") == null ? null : LocalDate.parse(x.str("to"));
        var k = kpis.compute(x.vis(), new KpiService.Filter(from, to, null, null));
        @SuppressWarnings("unchecked") var emp = (Map<String, Object>) ((Map<String, Object>) k.get("compliance")).get("employeeRate");
        return ok(x, shape.apply(k), "KPIs for " + x.vis().size() + " in-scope people: requests " + k.get("trainingRequests") + ", implementation rate " + ((Map<?, ?>) k.get("implementationRate")).get("display") + "%, total observed hours " + ((Map<?, ?>) k.get("totalHours")).get("value") + ", employee compliance rate " + emp.get("display") + "%.", List.of("kpi:rev" + x.s().config.revision()));
    }

    public List<Map<String, Object>> list(Caller c) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Tool t : tools.values()) if (t.roles().contains(c.role())) out.add(Map.of("name", t.name(), "description", t.description(), "inputSchema", Map.of("type", "object", "properties", Map.of("limit", Map.of("type", "integer"), "query", Map.of("type", "string"), "courseId", Map.of("type", "string")), "additionalProperties", false)));
        return out;
    }

    /** Invocation derives person, role and scope exclusively from the verified Caller; unknown or non-permitted tools are rejected. */
    public ToolResult call(Caller c, String name, Map<String, Object> args) {
        Tool t = tools.get(name);
        if (t == null) throw ApiException.invalid("UNKNOWN_TOOL", "Unknown tool");
        long t0 = System.currentTimeMillis(); String callId = UUID.randomUUID().toString();
        if (!t.roles().contains(c.role())) { audit.record(c, "TOOL_DENIED", "tool", name, "DENIED", null, Map.of("callId", callId), null); throw ApiException.forbidden(); }
        Map<String, Object> a = args == null ? Map.of() : args;
        for (String k : a.keySet()) {
            if (List.of("limit", "page", "query", "courseId", "from", "to", "runId", "importId").contains(k)) continue;
            if ("search_training_catalogue".equals(name)
                    && ("price".equals(k) && ("free".equals(a.get(k)) || "paid".equals(a.get(k)))
                    || "maxHours".equals(k) && a.get(k) instanceof Number hours && hours.doubleValue() >= 0
                        && Double.isFinite(hours.doubleValue())
                    || "hoursExclusive".equals(k) && a.get(k) instanceof Boolean)) continue;
            throw ApiException.bad("INVALID_INPUT", "Invalid argument " + k);
        }
        Snapshot s = data.get();
        try {
            ToolResult r = t.fn().apply(new Ctx(c, s, engine.compute(s), scope.visible(c), a));
            audit.record(c, "TOOL_INVOKED", "tool", name, "OK", null, Map.of("callId", callId, "durationMs", System.currentTimeMillis() - t0, "evidence", r.evidenceIds().size()), null);
            return r;
        } catch (ApiException e) { audit.record(c, "TOOL_INVOKED", "tool", name, "FAILED", null, Map.of("callId", callId, "code", e.code), null); throw e; }
    }
}
