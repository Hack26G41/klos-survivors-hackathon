package com.klx.learninghub.domain;

import com.klx.learninghub.domain.Model.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/** Periodic compliance snapshots (company, BU, team, manager), what-if comparison and configuration-impact comparison. */
@Service
public class TrendService {
    private final JdbcTemplate jdbc; private final DataService data; private final ComplianceEngine engine;
    public TrendService(JdbcTemplate jdbc, DataService data, ComplianceEngine engine) { this.jdbc = jdbc; this.data = data; this.engine = engine; }

    record Count(int employees, int compliant, int atRisk, int nonCompliant) {
        Count add(String status) {
            return switch (status) {
                case ComplianceEngine.COMPLIANT -> new Count(employees + 1, compliant + 1, atRisk, nonCompliant);
                case ComplianceEngine.AT_RISK -> new Count(employees + 1, compliant, atRisk + 1, nonCompliant);
                case ComplianceEngine.NON_COMPLIANT -> new Count(employees + 1, compliant, atRisk, nonCompliant + 1);
                default -> this;
            };
        }
        Map<String, Object> view() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("employees", employees); m.put("compliant", compliant); m.put("atRisk", atRisk); m.put("nonCompliant", nonCompliant);
            m.put("compliantPct", employees == 0 ? null : Math.round(1000.0 * compliant / employees) / 10.0);
            return m;
        }
    }

    private static final Count ZERO = new Count(0, 0, 0, 0);

    /** Counts per scope at a date. Scope keys: COMPANY|ALL, BU|name, TEAM|name, MANAGER|employeeId. */
    public Map<String, Count> counts(Snapshot s, LocalDate ref) {
        ComplianceResult r = engine.compute(s, ref);
        Map<String, Count> out = new LinkedHashMap<>();
        for (EmpStatus st : r.byEmployee().values()) {
            Emp e = s.emp(st.employeeId());
            if (e == null || !e.active(ref)) continue;
            List<String> keys = new ArrayList<>(List.of("COMPANY|ALL"));
            if (e.bu() != null) keys.add("BU|" + e.bu());
            if (e.team() != null) keys.add("TEAM|" + e.team());
            if (e.managerId() != null) keys.add("MANAGER|" + e.managerId());
            for (String k : keys) out.merge(k, ZERO.add(st.status()), (a, b) -> new Count(a.employees + b.employees, a.compliant + b.compliant, a.atRisk + b.atRisk, a.nonCompliant + b.nonCompliant));
        }
        return out;
    }

    public int snapshot(LocalDate day, Snapshot s) {
        Map<String, Count> c = counts(s, day);
        List<Object[]> rows = new ArrayList<>();
        for (var en : c.entrySet()) {
            String[] k = en.getKey().split("\\|", 2); Count v = en.getValue();
            rows.add(new Object[]{day, k[0], k[1], v.employees, v.compliant, v.atRisk, v.nonCompliant});
        }
        jdbc.update("delete from compliance_snapshot where taken_on = ?", day);
        jdbc.batchUpdate("insert into compliance_snapshot(taken_on, scope_type, scope_value, employees, compliant, at_risk, non_compliant) values (?,?,?,?,?,?,?)", rows);
        return rows.size();
    }

    /** Takes the snapshot for the reference date. */
    public int snapshotNow() { Snapshot s = data.get(); return snapshot(s.config.referenceDate(), s); }

    /** On first start (no history yet) reconstructs month-end history inside the configured interval by re-evaluating the engine read-only. */
    public int backfillIfEmpty() {
        Integer n = jdbc.queryForObject("select count(*) from compliance_snapshot", Integer.class);
        if (n != null && n > 0) return 0;
        Snapshot s = data.get(); LocalDate ref = s.config.referenceDate(), start = s.config.intervalStart();
        int done = 0;
        for (LocalDate d = start.withDayOfMonth(1).plusMonths(1).minusDays(1); d.isBefore(ref); d = d.plusMonths(1).withDayOfMonth(1).plusMonths(1).minusDays(1)) { snapshot(d, s); done++; }
        snapshot(ref, s);
        return done + 1;
    }

    public List<Map<String, Object>> series(String type, String value) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : jdbc.queryForList("select taken_on, employees, compliant, at_risk, non_compliant from compliance_snapshot where scope_type = ? and scope_value = ? order by taken_on", type, value)) {
            Count c = new Count((Integer) r.get("employees"), (Integer) r.get("compliant"), (Integer) r.get("at_risk"), (Integer) r.get("non_compliant"));
            Map<String, Object> m = new LinkedHashMap<>(); m.put("date", r.get("taken_on").toString()); m.putAll(c.view());
            out.add(m);
        }
        return out;
    }

    /** Impact of evaluating snapshot b (candidate config / other date) against snapshot a. Read-only. */
    public Map<String, Object> compare(Snapshot a, Snapshot b, LocalDate refA, LocalDate refB) {
        ComplianceResult ra = engine.compute(a, refA), rb = engine.compute(b, refB);
        Map<String, Obligation> oa = new HashMap<>();
        for (Obligation o : ra.obligations()) oa.put(o.employeeId() + "|" + o.key(), o);
        Map<String, int[]> trans = new TreeMap<>(); Set<UUID> emps = new HashSet<>(); int changed = 0;
        List<Map<String, Object>> sample = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Obligation o : rb.obligations()) {
            String k = o.employeeId() + "|" + o.key(); seen.add(k);
            Obligation p = oa.get(k); String from = p == null ? "NEW" : p.compliance();
            if (from.equals(o.compliance())) continue;
            changed++; emps.add(o.employeeId()); trans.computeIfAbsent(from + ">" + o.compliance(), x -> new int[1])[0]++;
            if (sample.size() < 25) { Emp e = b.emp(o.employeeId()); sample.add(Map.of("employee", e == null ? "" : e.name(), "title", String.valueOf(o.title()), "from", from, "to", o.compliance())); }
        }
        for (var en : oa.entrySet()) if (!seen.contains(en.getKey())) { changed++; emps.add(en.getValue().employeeId()); trans.computeIfAbsent(en.getValue().compliance() + ">GONE", x -> new int[1])[0]++; }
        List<Map<String, Object>> tl = new ArrayList<>();
        for (var en : trans.entrySet()) { String[] ft = en.getKey().split(">"); tl.add(Map.of("from", ft[0], "to", ft[1], "count", en.getValue()[0])); }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("current", counts(a, refA).getOrDefault("COMPANY|ALL", ZERO).view()); out.put("proposed", counts(b, refB).getOrDefault("COMPANY|ALL", ZERO).view());
        out.put("employeesChanging", emps.size()); out.put("obligationsChanging", changed); out.put("transitions", tl); out.put("sample", sample);
        return out;
    }
}
