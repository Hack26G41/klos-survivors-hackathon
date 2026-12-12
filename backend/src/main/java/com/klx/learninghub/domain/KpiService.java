package com.klx.learninghub.domain;

import com.klx.learninghub.domain.Model.*;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/** KPI definitions of FD 374 / 371. Every figure carries its numerator, denominator and availability. */
@Service
public class KpiService {
    private final DataService data; private final ComplianceEngine engine;
    public KpiService(DataService data, ComplianceEngine engine) { this.data = data; this.engine = engine; }

    public record Filter(LocalDate from, LocalDate to, String bu, String category, UUID employee) {
        public Filter(LocalDate from, LocalDate to, String bu, String category) { this(from, to, bu, category, null); }
    }

    static Map<String, Object> rate(long num, long den) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("numerator", num); m.put("denominator", den); m.put("available", den > 0);
        BigDecimal v = den == 0 ? null : BigDecimal.valueOf(num).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(den), 12, RoundingMode.HALF_UP);
        m.put("value", v); m.put("display", v == null ? "N/A" : v.setScale(2, RoundingMode.HALF_UP).toPlainString());
        return m;
    }

    public Map<String, Object> compute(Set<UUID> scope, Filter f) {
        Snapshot s = data.get(); Config cfg = s.config; LocalDate ref = cfg.referenceDate();
        LocalDate from = f.from() == null ? cfg.intervalStart() : f.from(), to = f.to() == null ? cfg.intervalEnd() : f.to();
        if (from.isAfter(to)) throw new com.klx.learninghub.common.ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "BAD_INTERVAL", "from must not be after to");
        ComplianceResult cr = engine.compute(s);
        Set<UUID> pop = new LinkedHashSet<>();
        for (UUID id : scope) {
            Emp e = s.emp(id);
            if (e == null || !e.active(ref)) continue;
            if (f.employee() != null && !f.employee().equals(id)) continue;
            if (f.bu() != null && !f.bu().equals(buOf(e))) continue;
            if (f.category() != null && !f.category().equals(e.category())) continue;
            pop.add(id);
        }
        // ---- requests
        long requests = 0, approved = 0, implemented = 0;
        for (Request r : s.requests.values()) {
            if (!pop.contains(r.employeeId()) || r.date() == null || r.date().isBefore(from) || r.date().isAfter(to)) continue;
            requests++;
            if ("APPROVED".equals(r.state())) {
                approved++;
                boolean linked = s.activities.stream().anyMatch(a -> r.requestId().equals(a.requestId()) && r.employeeId().equals(a.employeeId())
                        && (a.completed() || (a.progress() != null && a.progress().signum() > 0) || (a.hours() != null && a.hours().signum() > 0)));
                if (linked) implemented++;
            }
        }
        // ---- activity
        long completed = 0, inProgress = 0, notStarted = 0, undated = 0, missingHours = 0, records = 0;
        BigDecimal hours = BigDecimal.ZERO;
        Set<String> courses = new HashSet<>(), participations = new HashSet<>();
        Map<String, Long> byProvider = new TreeMap<>();
        LocalDate minAct = null, maxAct = null;
        for (Activity a : s.activities) {
            if (a.employeeId() == null || !pop.contains(a.employeeId())) continue;
            if (a.activityDate() == null) { undated++; continue; }
            if (a.activityDate().isBefore(from) || a.activityDate().isAfter(to)) continue;
            records++;
            byProvider.merge(a.provider(), 1L, Long::sum);
            if (minAct == null || a.activityDate().isBefore(minAct)) minAct = a.activityDate();
            if (maxAct == null || a.activityDate().isAfter(maxAct)) maxAct = a.activityDate();
            if (a.completed()) completed++; else if (a.progress() != null && a.progress().signum() > 0) inProgress++; else notStarted++;
            if (a.hours() != null) hours = hours.add(a.hours()); else missingHours++;
            courses.add(a.provider() + "|" + (a.contentId() != null ? a.contentId() : a.courseId()));
            participations.add(a.employeeId() + "|" + (a.courseId() != null ? a.courseId() : a.provider() + a.contentId()));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("referenceDate", ref); out.put("configRevision", cfg.revision());
        out.put("interval", Map.of("from", from, "to", to));
        out.put("population", Map.of("activeEmployees", pop.size()));
        out.put("trainingRequests", requests);
        out.put("implementedTrainings", implemented);
        out.put("approvedRequests", approved);
        out.put("implementationRate", rate(implemented, approved));
        out.put("trainingStatus", Map.of("completed", completed, "inProgress", inProgress, "notStarted", notStarted));
        out.put("activityRecords", records);
        Map<String, Object> th = new LinkedHashMap<>();
        th.put("value", hours.setScale(4, RoundingMode.HALF_UP)); th.put("observed", true); th.put("recordsMissingHours", missingHours);
        out.put("totalHours", th);
        Map<String, Object> ah = new LinkedHashMap<>();
        ah.put("available", !pop.isEmpty()); ah.put("denominator", pop.size());
        ah.put("value", pop.isEmpty() ? null : hours.divide(BigDecimal.valueOf(pop.size()), 4, RoundingMode.HALF_UP));
        out.put("averageHours", ah);
        out.put("distinctCourses", courses.size()); out.put("individualParticipations", participations.size());
        out.put("undatedRecordsExcluded", undated);
        out.put("coverage", Map.of("recordsByProvider", byProvider, "firstActivity", String.valueOf(minAct), "lastActivity", String.valueOf(maxAct),
                "note", "Rows outside the interval stay in history; missing periods are not extrapolated."));

        // ---- compliance (as of reference date, independent of activity interval)
        long oblNum = 0, oblDen = 0, empNum = 0, empDen = 0, unresolved = 0, notApplicable = 0, oblAtRisk = 0, empAtRisk = 0;
        Map<String, long[]> bu = new TreeMap<>(); // [oblNum, oblDen, empNum, empDen, activeHeadcount]
        Map<String, long[]> course = new TreeMap<>(); // [compliant incl AR employees, concerned employees]
        for (UUID id : pop) {
            Emp e = s.emp(id); String b = buOf(e);
            long[] row = bu.computeIfAbsent(b, k -> new long[5]); row[4]++;
            EmpStatus st = cr.byEmployee().get(id);
            if (st == null) continue;
            for (Obligation o : cr.byEmployeeObl().getOrDefault(id, List.of())) {
                oblDen++; row[1]++;
                if (!o.compliance().equals(ComplianceEngine.NON_COMPLIANT)) { oblNum++; row[0]++; if (o.compliance().equals(ComplianceEngine.AT_RISK)) oblAtRisk++; }
                if (o.kind().equals("TRAINING")) {
                    long[] cc = course.computeIfAbsent(o.refId(), k -> new long[2]);
                    cc[1]++; if (!o.compliance().equals(ComplianceEngine.NON_COMPLIANT)) cc[0]++;
                }
            }
            switch (st.status()) {
                case ComplianceEngine.UNRESOLVED -> unresolved++;
                case ComplianceEngine.NOT_APPLICABLE -> notApplicable++;
                default -> { empDen++; row[3]++; if (!st.status().equals(ComplianceEngine.NON_COMPLIANT)) { empNum++; row[2]++; if (st.status().equals(ComplianceEngine.AT_RISK)) empAtRisk++; } }
            }
            if (st.status().equals(ComplianceEngine.UNRESOLVED)) { /* known obligations still counted above */ }
        }
        Map<String, Object> comp = new LinkedHashMap<>();
        comp.put("obligationRate", rate(oblNum, oblDen)); comp.put("employeeRate", rate(empNum, empDen));
        // FD 371 counts At Risk as compliant; expose the split so every client can label the rate honestly.
        comp.put("rateBasis", "COMPLIANT_INCLUDING_AT_RISK"); comp.put("obligationAtRiskIncluded", oblAtRisk); comp.put("employeeAtRiskIncluded", empAtRisk);
        comp.put("unresolvedEmployees", unresolved); comp.put("notApplicableEmployees", notApplicable);
        Map<String, Long> breakdown = new TreeMap<>();
        for (UUID id : pop) { EmpStatus st = cr.byEmployee().get(id); breakdown.merge(st == null ? "NOT_APPLICABLE" : st.status(), 1L, Long::sum); }
        comp.put("employeeStatusBreakdown", breakdown);
        List<Map<String, Object>> byBu = new ArrayList<>();
        for (var e : bu.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("businessUnit", e.getKey()); m.put("activeEmployees", e.getValue()[4]);
            m.put("obligationRate", rate(e.getValue()[0], e.getValue()[1])); m.put("employeeRate", rate(e.getValue()[2], e.getValue()[3]));
            byBu.add(m);
        }
        comp.put("byBusinessUnit", byBu);
        List<Map<String, Object>> byCourse = new ArrayList<>();
        for (var e : course.entrySet()) {
            Course c = s.courses.get(e.getKey());
            byCourse.add(Map.of("courseId", e.getKey(), "title", c == null ? e.getKey() : String.valueOf(c.title()), "complianceRate", rate(e.getValue()[0], e.getValue()[1])));
        }
        comp.put("byTraining", byCourse);
        out.put("compliance", comp);
        return out;
    }

    public static String buOf(Emp e) { return e.bu() == null ? "Unknown" : e.bu(); }
}
