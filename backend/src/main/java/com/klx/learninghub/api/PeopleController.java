package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1")
public class PeopleController {
    private final DataService data; private final ScopeService scope; private final ComplianceEngine engine;
    public PeopleController(DataService data, ScopeService scope, ComplianceEngine engine) { this.data = data; this.scope = scope; this.engine = engine; }

    private static final Map<String, Comparator<Map<String, Object>>> SORTS = Map.of(
            "name", Comparator.comparing(m -> String.valueOf(m.get("name")), String.CASE_INSENSITIVE_ORDER),
            "businessUnit", Comparator.comparing(m -> String.valueOf(m.get("businessUnit"))),
            "complianceStatus", Comparator.comparing(m -> String.valueOf(m.get("complianceStatus"))),
            "email", Comparator.comparing(m -> String.valueOf(m.get("email"))));

    @GetMapping("/employees")
    public Page<Map<String, Object>> employees(Caller c, @RequestParam(required = false) String q, @RequestParam(required = false) String businessUnit,
                                               @RequestParam(required = false) String category, @RequestParam(required = false) String status,
                                               @RequestParam(required = false) Boolean activeOnly, @RequestParam(required = false) String sort,
                                               @RequestParam(required = false) String dir, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        Snapshot s = data.get(); ComplianceResult cr = engine.compute(s);
        Set<UUID> vis = scope.visible(c);                       // scope precedes filters, sort, totals and pagination
        String needle = q == null ? null : q.toLowerCase();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (UUID id : vis) {
            Emp e = s.emp(id);
            if (e == null) continue;
            if (Boolean.TRUE.equals(activeOnly) && !e.active(s.config.referenceDate())) continue;
            if (businessUnit != null && !businessUnit.equals(e.bu())) continue;
            if (category != null && !category.equals(e.category())) continue;
            EmpStatus st = cr.byEmployee().get(id);
            if (status != null && (st == null || !status.equals(st.status()))) continue;
            if (needle != null && !(e.name().toLowerCase().contains(needle) || String.valueOf(e.display()).toLowerCase().contains(needle))) continue;
            rows.add(Views.emp(e, st));
        }
        rows.sort(Comparator.comparing(m -> String.valueOf(m.get("name")), String.CASE_INSENSITIVE_ORDER));
        Page.sort(rows, sort, dir, SORTS);
        return Page.of(rows, page, size);
    }

    @GetMapping("/employees/{id}")
    public Map<String, Object> employee(Caller c, @PathVariable String id) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        Emp e = scope.requireVisible(c, scope.parse(id));
        Snapshot s = data.get(); ComplianceResult cr = engine.compute(s);
        Map<String, Object> m = Views.emp(e, cr.byEmployee().get(e.id()));
        m.put("entryDate", e.entry()); m.put("internalizationDate", e.intern()); m.put("leaveDate", e.leave());
        m.put("obligations", cr.byEmployeeObl().getOrDefault(e.id(), List.of()).stream().map(o -> Views.obligation(o, s)).toList());
        return m;
    }

    @GetMapping("/employees/me/learning-history")
    public Page<Map<String, Object>> myHistory(Caller c, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("EMPLOYEE");
        return history(c.employeeId(), page, size);
    }

    /** Courses the person is enrolled in or assigned, with where they stand: an enrolment shows here at once, before any provider reports activity. */
    @GetMapping("/employees/me/courses")
    public List<Map<String, Object>> myCourses(Caller c) {
        c.require("EMPLOYEE");
        Snapshot s = data.get(); java.time.LocalDate ref = s.config.referenceDate();
        List<Map<String, Object>> rows = new ArrayList<>(); Set<String> seen = new HashSet<>();
        // one row per course and kind: a mandatory obligation and a voluntary new attempt at the same course are both shown
        List<Assignment> latestFirst = s.assignments.stream().filter(a -> c.employeeId().equals(a.employeeId()) && "ACTIVE".equals(a.state()) && !"RECOMMENDED".equals(a.type()))
                .sorted(Comparator.comparing(Assignment::assigned, Comparator.nullsFirst(Comparator.naturalOrder())).reversed()).toList();
        for (Assignment a : latestFirst) {
            if (!seen.add(a.courseId() + "|" + a.type())) continue;
            Course co = s.courses.get(a.courseId());
            List<Activity> all = s.activities.stream().filter(x -> c.employeeId().equals(x.employeeId()) && a.courseId().equals(x.courseId())).toList();
            java.time.LocalDate since = a.assigned();
            // A voluntary enrolment is a new attempt: only activity from its date counts, an earlier completion stays as history.
            // A mandatory obligation counts every completion up to the reference date, as compliance does (FD 3.6).
            boolean attempt = "VOLUNTARY".equals(a.type()) && since != null;
            java.util.function.Predicate<Activity> inAttempt = x -> !attempt || (x.completed() ? x.completionDate() != null && !x.completionDate().isBefore(since)
                    : (x.activityDate() != null && !x.activityDate().isBefore(since)));
            List<Activity> acts = all.stream().filter(inAttempt).toList();
            boolean done = acts.stream().anyMatch(x -> x.completed() && (x.completionDate() == null || !x.completionDate().isAfter(ref)));
            java.math.BigDecimal progress = acts.stream().map(Activity::progress).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
            java.time.LocalDate earlier = !attempt ? null : all.stream().filter(x -> x.completed() && x.completionDate() != null && x.completionDate().isBefore(since)).map(Activity::completionDate).max(Comparator.naturalOrder()).orElse(null);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("courseId", a.courseId()); m.put("title", co == null ? a.courseId() : co.title()); m.put("provider", co == null ? null : co.provider()); m.put("url", co == null ? null : co.url());
            m.put("type", a.type()); m.put("assignedDate", a.assigned()); m.put("targetDate", a.target());
            m.put("status", done ? "COMPLETED" : acts.isEmpty() ? "NOT_STARTED" : "IN_PROGRESS"); m.put("progress", progress); m.put("completedBefore", earlier);
            rows.add(m);
        }
        rows.sort(Comparator.comparing((Map<String, Object> m) -> "COMPLETED".equals(m.get("status"))).thenComparing(m -> String.valueOf(m.get("assignedDate")), Comparator.reverseOrder()));
        return rows;
    }

    @GetMapping("/employees/{id}/learning-history")
    public Page<Map<String, Object>> history(Caller c, @PathVariable String id, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("MANAGER", "TRAINING");
        scope.requireVisible(c, scope.parse(id));
        return history(UUID.fromString(id), page, size);
    }

    private Page<Map<String, Object>> history(UUID emp, Integer page, Integer size) {
        Snapshot s = data.get();
        List<Map<String, Object>> rows = s.activities.stream().filter(a -> emp.equals(a.employeeId()))
                .sorted(Comparator.comparing((Activity a) -> a.activityDate() == null ? java.time.LocalDate.MIN : a.activityDate()).reversed().thenComparing(Activity::id))
                .map(a -> Views.activity(a, s)).collect(Collectors.toList());
        return Page.of(rows, page, size);
    }

    /** BU / team hierarchy with active headcount for assignment targeting. */
    @GetMapping("/organization")
    public Map<String, Object> organization(Caller c) {
        c.require("MANAGER", "TRAINING");
        Snapshot s = data.get(); var ref = s.config.referenceDate();
        Set<UUID> vis = scope.visible(c);
        Map<String, Map<String, Integer>> tree = new TreeMap<>();
        Set<String> roles = new TreeSet<>();
        for (UUID id : vis) {
            Emp e = s.emp(id);
            if (e == null || !e.active(ref)) continue;
            String bu = e.bu() == null ? "Unknown" : e.bu();
            tree.computeIfAbsent(bu, k -> new TreeMap<>()).merge(e.team() == null ? "(none)" : e.team(), 1, Integer::sum);
            if (e.role() != null) roles.add(e.role());
        }
        List<Map<String, Object>> bus = new ArrayList<>();
        for (var b : tree.entrySet()) bus.add(Map.of("name", b.getKey(), "headcount", b.getValue().values().stream().mapToInt(Integer::intValue).sum(),
                "departments", b.getValue().entrySet().stream().map(d -> Map.of("name", d.getKey(), "headcount", d.getValue())).toList()));
        return Map.of("referenceDate", ref, "businessUnits", bus, "roles", roles, "diagnostics", s.graphDiagnostics);
    }
}
