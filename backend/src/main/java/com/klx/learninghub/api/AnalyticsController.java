package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

/** Compliance, KPIs, dashboards, learning paths, platform access and CSV reports. All reads pass through ScopeService. */
@RestController
@RequestMapping("/api/v1")
public class AnalyticsController {
    private final DataService data; private final ScopeService scope; private final ComplianceEngine engine; private final KpiService kpis; private final AuditService audit;
    public AnalyticsController(DataService data, ScopeService scope, ComplianceEngine engine, KpiService kpis, AuditService audit) { this.data = data; this.scope = scope; this.engine = engine; this.kpis = kpis; this.audit = audit; }

    @GetMapping("/compliance")
    public Map<String, Object> compliance(Caller c, @RequestParam(required = false) String status, @RequestParam(required = false) String kind, @RequestParam(required = false) String employeeId,
                                          @RequestParam(required = false) String businessUnit, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        Snapshot s = data.get(); ComplianceResult cr = engine.compute(s); Set<UUID> vis = scope.activeVisible(c);
        UUID only = employeeId == null ? null : scope.parse(employeeId);
        if (only != null && !vis.contains(only)) throw ApiException.notFound();
        List<Map<String, Object>> rows = new ArrayList<>(); Map<String, Long> counts = new TreeMap<>();
        for (Obligation o : cr.obligations()) {
            if (!vis.contains(o.employeeId())) continue;
            if (only != null && !only.equals(o.employeeId())) continue;
            Emp e = s.emp(o.employeeId());
            if (businessUnit != null && !businessUnit.equals(KpiService.buOf(e))) continue;
            if (kind != null && !kind.equalsIgnoreCase(o.kind())) continue;
            counts.merge(o.compliance(), 1L, Long::sum);
            if (status != null && !status.equalsIgnoreCase(o.compliance())) continue;
            rows.add(Views.obligation(o, s));
        }
        rows.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("deadline"))).thenComparing(m -> String.valueOf(m.get("employeeName"))).thenComparing(m -> String.valueOf(m.get("key"))));
        Page<Map<String, Object>> p = Page.of(rows, page, size);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", p.items()); out.put("page", p.page()); out.put("size", p.size()); out.put("total", p.total());
        out.put("referenceDate", s.config.referenceDate()); out.put("configRevision", s.config.revision()); out.put("obligationStatusCounts", counts);
        Map<String, Long> emp = new TreeMap<>();
        for (UUID id : vis) { EmpStatus st = cr.byEmployee().get(id); if (st != null) emp.merge(st.status(), 1L, Long::sum); }
        out.put("employeeStatusCounts", emp); out.put("diagnostics", cr.diagnostics().size());
        return out;
    }

    @GetMapping("/kpis")
    public Map<String, Object> kpis(Caller c, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
                                    @RequestParam(required = false) String businessUnit, @RequestParam(required = false) String category,
                                    @RequestParam(required = false) String employeeId) {
        c.require("MANAGER", "TRAINING");
        Set<UUID> vis = scope.visible(c);
        UUID one = employeeId == null || employeeId.isBlank() ? null : scope.parse(employeeId);
        if (one != null && !vis.contains(one)) throw ApiException.notFound();
        return kpis.compute(vis, new KpiService.Filter(from, to, businessUnit, category, one));
    }

    @GetMapping("/dashboards")
    public Map<String, Object> dashboard(Caller c, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        Snapshot s = data.get(); ComplianceResult cr = engine.compute(s); LocalDate ref = s.config.referenceDate();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("role", c.role()); out.put("referenceDate", ref); out.put("configRevision", s.config.revision());
        Set<UUID> vis = scope.activeVisible(c);
        if (c.is("EMPLOYEE")) {
            EmpStatus st = cr.byEmployee().get(c.employeeId());
            out.put("status", st == null ? "NOT_APPLICABLE" : st.status());
            List<Obligation> mine = cr.byEmployeeObl().getOrDefault(c.employeeId(), List.of());
            out.put("obligationCounts", Map.of("compliant", st == null ? 0 : st.compliant(), "atRisk", st == null ? 0 : st.atRisk(), "nonCompliant", st == null ? 0 : st.nonCompliant()));
            // Every non-compliant or at-risk obligation (plus any other unfinished one with a deadline), most urgent first.
            // The nearest upcoming deadline is pinned on top; then overdue non-compliant (oldest first), at risk, the rest. Undated items last.
            var needs = new ArrayList<>(mine.stream().filter(o -> "NON_COMPLIANT".equals(o.compliance()) || "AT_RISK".equals(o.compliance())
                    || (!"COMPLETED".equals(o.trainingStatus()) && o.deadline() != null)).toList());
            Comparator<Obligation> byDate = Comparator.comparing(Obligation::deadline, Comparator.nullsLast(Comparator.naturalOrder()));
            needs.sort(Comparator.<Obligation>comparingInt(o -> "NON_COMPLIANT".equals(o.compliance()) ? 0 : "AT_RISK".equals(o.compliance()) ? 1 : 2).thenComparing(byDate));
            needs.stream().filter(o -> o.deadline() != null && !o.deadline().isBefore(ref)).min(byDate).ifPresent(first -> { needs.remove(first); needs.add(0, first); });
            int sz = Math.max(1, Math.min(size, 200)), from = Math.min(Math.max(0, page) * sz, needs.size());
            out.put("deadlines", needs.subList(from, Math.min(needs.size(), from + sz)).stream().map(o -> {
                Map<String, Object> m = new LinkedHashMap<>(Views.obligation(o, s));
                var course = "TRAINING".equals(o.kind()) ? s.courses.get(o.refId()) : null;
                if (course != null) {
                    Map<String, Object> cm = new LinkedHashMap<>();
                    cm.put("id", course.courseId()); cm.put("title", String.valueOf(course.title())); cm.put("free", course.cost() != null && course.cost().signum() == 0);
                    cm.put("orderable", course.orderable()); cm.put("suspended", course.suspended()); cm.put("active", course.active()); cm.put("url", course.url());
                    cm.put("enrolled", s.assignments.stream().anyMatch(a -> a.employeeId().equals(c.employeeId()) && course.courseId().equals(a.courseId()) && "ACTIVE".equals(a.state()) && !"RECOMMENDED".equals(a.type())));
                    m.put("course", cm);
                }
                return m;
            }).toList());
            out.put("page", page); out.put("size", sz);
            out.put("deadlinesTotal", needs.size()); out.put("obligationTotal", mine.size());
            out.put("pendingRecommendations", s.assignments.stream().filter(a -> a.employeeId().equals(c.employeeId()) && a.type().equals("RECOMMENDED") && a.state().equals("ACTIVE")).count());
            out.put("openRequests", s.requests.values().stream().filter(r -> r.employeeId().equals(c.employeeId()) && "PENDING".equals(r.state())).count());
            out.put("recentActivity", s.activities.stream().filter(a -> c.employeeId().equals(a.employeeId()) && a.activityDate() != null).sorted(Comparator.comparing(Activity::activityDate).reversed()).limit(5).map(a -> Views.activity(a, s)).toList());
        } else {
            Map<String, Long> counts = new TreeMap<>(); List<Map<String, Object>> team = new ArrayList<>(); List<Map<String, Object>> attention = new ArrayList<>();
            for (UUID id : vis) {
                Emp e = s.emp(id); if (e == null || !e.active(ref)) continue;
                EmpStatus st = cr.byEmployee().get(id);
                counts.merge(st == null ? "NOT_APPLICABLE" : st.status(), 1L, Long::sum);
                if (c.is("MANAGER")) team.add(Views.emp(e, st));
            }
            out.put("employeeStatusCounts", counts); out.put("headcount", counts.values().stream().mapToLong(Long::longValue).sum());
            for (Obligation o : cr.obligations()) if (vis.contains(o.employeeId()) && !o.compliance().equals(ComplianceEngine.COMPLIANT)) attention.add(Views.obligation(o, s));
            attention.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("deadline"))));
            out.put("attention", attention.stream().limit(c.is("MANAGER") ? 25 : 10).toList()); out.put("attentionTotal", attention.size());
            if (c.is("MANAGER")) { team.sort(Comparator.comparing(m -> String.valueOf(m.get("name")))); out.put("team", team); }
            else out.put("kpis", kpis.compute(vis, new KpiService.Filter(null, null, null, null)));
        }
        return out;
    }

    // ---------------------------------------------------------------- learning paths
    @GetMapping("/learning-paths")
    public Map<String, Object> paths(Caller c) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        Snapshot s = data.get(); Set<UUID> vis = scope.visible(c); LocalDate ref = s.config.referenceDate();
        List<Map<String, Object>> defs = new ArrayList<>();
        for (var p : s.pathNames.entrySet()) {
            // a personal career path is listed only to people who can see its owner
            if (p.getKey().startsWith("CAREER-") && s.pathAssignments.stream().noneMatch(x -> x.pathId().equals(p.getKey()) && vis.contains(x.employeeId()))) continue;
            List<Map<String, Object>> mods = new ArrayList<>();
            for (PathModule m : s.pathModules) if (m.pathId().equals(p.getKey())) mods.add(Map.of("moduleId", m.moduleId(), "courseId", m.courseId(), "courseTitle", s.courses.containsKey(m.courseId()) ? String.valueOf(s.courses.get(m.courseId()).title()) : m.courseId(), "mandatory", m.mandatory(), "sequence", m.sequence()));
            defs.add(Map.of("id", p.getKey(), "name", String.valueOf(p.getValue()), "modules", mods));
        }
        List<Map<String, Object>> assigns = new ArrayList<>();
        for (PathAssign a : s.pathAssignments) {
            if (!vis.contains(a.employeeId())) continue;
            List<PathModule> mods = s.pathModules.stream().filter(m -> m.pathId().equals(a.pathId())).toList();
            long mandatory = mods.stream().filter(PathModule::mandatory).count(), done = 0;
            List<Map<String, Object>> ms = new ArrayList<>();
            for (PathModule m : mods) {
                // a module counts once, however many provider or supplementary activities exist
                var evidence = s.activities.stream().filter(x -> a.employeeId().equals(x.employeeId()) && m.courseId().equals(x.courseId()) && x.completed() && x.completionDate() != null && !x.completionDate().isAfter(ref))
                        .min(Comparator.comparing(Activity::completionDate)).orElse(null);
                boolean complete = evidence != null;
                if (complete && m.mandatory()) done++;
                Map<String, Object> mm = new LinkedHashMap<>();
                mm.put("moduleId", m.moduleId()); mm.put("courseId", m.courseId()); mm.put("courseTitle", s.courses.containsKey(m.courseId()) ? String.valueOf(s.courses.get(m.courseId()).title()) : m.courseId()); mm.put("mandatory", m.mandatory()); mm.put("sequence", m.sequence()); mm.put("complete", complete);
                mm.put("evidence", evidence == null ? null : evidence.provider() + ":" + evidence.sourceFile() + "#" + evidence.sourceRow()); mm.put("completionDate", evidence == null ? null : evidence.completionDate());
                ms.add(mm);
            }
            Map<String, Object> m = new LinkedHashMap<>();
            Emp e = s.emp(a.employeeId());
            m.put("assignmentId", a.id()); m.put("employeeId", a.employeeId()); m.put("employeeName", e == null ? null : e.name()); m.put("pathId", a.pathId()); m.put("pathName", s.pathNames.get(a.pathId()));
            m.put("assignedDate", a.assigned()); m.put("targetDate", a.target()); m.put("modules", ms);
            m.put("mandatoryModules", mandatory); m.put("completedMandatoryModules", done);
            m.put("progress", mandatory == 0 ? null : Math.round(done * 10000.0 / mandatory) / 100.0);
            m.put("progressAvailable", mandatory > 0);
            if (mandatory == 0) m.put("validation", "EMPTY_MANDATORY_SET");
            m.put("complete", mandatory > 0 && done == mandatory);
            assigns.add(m);
        }
        return Map.of("paths", defs, "assignments", assigns);
    }

    // ---------------------------------------------------------------- platform access
    @GetMapping("/platform-access")
    public Page<Map<String, Object>> access(Caller c, @RequestParam(required = false) String employeeId, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        Snapshot s = data.get(); Set<UUID> vis = scope.visible(c);
        UUID only = employeeId == null ? null : scope.parse(employeeId);
        if (only != null && !vis.contains(only)) throw ApiException.notFound();
        List<UUID> ids = only != null ? List.of(only) : new ArrayList<>(vis);
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Access> ent = new HashMap<>();
        for (Access a : s.access) ent.put(a.employeeId() + "|" + a.provider().toLowerCase(), a);
        for (UUID id : ids) {
            Emp e = s.emp(id);
            if (e == null) continue;
            if (!c.is("EMPLOYEE") && !e.active(s.config.referenceDate())) continue;
            for (String prov : List.of("IFCAM", "LinkedIn", "Pluralsight")) {
                Access a = ent.get(id + "|" + prov.toLowerCase());
                long act = s.activities.stream().filter(x -> id.equals(x.employeeId()) && prov.equalsIgnoreCase(x.provider())).count();
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("employeeId", id); m.put("employeeName", e.name()); m.put("provider", prov);
                m.put("entitlement", a == null ? "UNKNOWN" : a.state()); m.put("renewalDate", a == null ? null : a.renewal());
                m.put("activityAssociation", act > 0); m.put("activityRecords", act);
                rows.add(m);
            }
        }
        rows.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("employeeName"))).thenComparing(m -> String.valueOf(m.get("provider"))));
        return Page.of(rows, page, size);
    }

    // ---------------------------------------------------------------- reports
    static String cell(Object v) {
        if (v == null) return "";
        String s = v.toString();
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0 && !s.matches("[-+]?\\d+(\\.\\d+)?")) s = "'" + s;     // neutralize spreadsheet formulas
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    private ResponseEntity<byte[]> csv(Caller c, String name, List<String> header, List<List<Object>> rows, String filters) {
        Snapshot s = data.get();
        StringBuilder sb = new StringBuilder("﻿");
        sb.append(String.join(",", header)).append("\r\n");
        for (List<Object> r : rows) { sb.append(String.join(",", r.stream().map(AnalyticsController::cell).toList())).append("\r\n"); }
        audit.record(c, "EXPORT_CREATED", "report", name, "OK", null, Map.of("rows", rows.size(), "filters", filters, "configRevision", s.config.revision()), null);
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + ".csv\"")
                .header("X-Config-Revision", String.valueOf(s.config.revision())).header("X-Reference-Date", String.valueOf(s.config.referenceDate()))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/reports/learning")
    public ResponseEntity<byte[]> learning(Caller c, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(required = false) String businessUnit) {
        c.require("MANAGER", "TRAINING");
        Snapshot s = data.get(); Set<UUID> vis = scope.visible(c);
        LocalDate f = from == null ? s.config.intervalStart() : from, t = to == null ? s.config.intervalEnd() : to;
        List<List<Object>> rows = new ArrayList<>();
        for (Activity a : s.activities) {
            if (a.employeeId() == null || !vis.contains(a.employeeId()) || a.activityDate() == null || a.activityDate().isBefore(f) || a.activityDate().isAfter(t)) continue;
            Emp e = s.emp(a.employeeId());
            if (businessUnit != null && !businessUnit.equals(KpiService.buOf(e))) continue;
            Course co = a.courseId() == null ? null : s.courses.get(a.courseId());
            rows.add(List.of(e.id().toString(), e.name(), KpiService.buOf(e), a.provider(), a.courseId() == null ? "" : a.courseId(), co == null ? String.valueOf(a.contentName()) : String.valueOf(co.title()),
                    a.progress() == null ? "" : a.progress(), a.completed(), a.completionDate() == null ? "" : a.completionDate(), a.activityDate(), a.hours() == null ? "" : a.hours(), a.sourceFile() + "#" + a.sourceRow()));
        }
        return csv(c, "learning-report", List.of("EmployeeId", "Name", "BusinessUnit", "Provider", "CourseId", "Title", "ProgressPercent", "Completed", "CompletionDate", "ActivityDate", "ObservedHours", "Source"), rows, f + ".." + t + " bu=" + businessUnit);
    }

    @GetMapping("/reports/compliance")
    public ResponseEntity<byte[]> complianceReport(Caller c, @RequestParam(required = false) String status, @RequestParam(required = false) String businessUnit) {
        c.require("MANAGER", "TRAINING");
        Snapshot s = data.get(); Set<UUID> vis = scope.visible(c); ComplianceResult cr = engine.compute(s);
        List<List<Object>> rows = new ArrayList<>();
        for (Obligation o : cr.obligations()) {
            if (!vis.contains(o.employeeId())) continue;
            Emp e = s.emp(o.employeeId());
            if (businessUnit != null && !businessUnit.equals(KpiService.buOf(e))) continue;
            if (status != null && !status.equalsIgnoreCase(o.compliance())) continue;
            rows.add(List.of(e.id().toString(), e.name(), KpiService.buOf(e), o.kind(), o.refId(), o.title(), o.deadline() == null ? "" : o.deadline(), o.completion() == null ? "" : o.completion(), o.trainingStatus(), o.compliance(), String.join(";", o.sources())));
        }
        return csv(c, "compliance-report", List.of("EmployeeId", "Name", "BusinessUnit", "Kind", "RefId", "Title", "Deadline", "CompletionDate", "TrainingStatus", "Compliance", "Sources"), rows, "status=" + status + " bu=" + businessUnit);
    }
}
