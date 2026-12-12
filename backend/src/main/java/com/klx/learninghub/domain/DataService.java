package com.klx.learninghub.domain;

import com.klx.learninghub.domain.Model.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class DataService {
    private final JdbcTemplate jdbc;
    private final AtomicLong version = new AtomicLong();
    private volatile Snapshot cached;

    public DataService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** True when the person reports to someone else who is active at the reference date: the Manager approval stage then has someone to decide it. */
    public static boolean hasActiveManager(Snapshot s, UUID emp, LocalDate ref) {
        Emp e = s.emp(emp);
        if (e == null || e.managerId() == null || e.managerId().equals(emp)) return false;
        Emp m = s.emp(e.managerId());
        return m != null && m.active(ref);
    }

    public void invalidate() { version.incrementAndGet(); cached = null; }

    public Snapshot get() {
        Snapshot s = cached;
        if (s != null) return s;
        synchronized (this) {
            if (cached == null) cached = load(version.get());
            return cached;
        }
    }

    private static LocalDate d(Date x) { return x == null ? null : x.toLocalDate(); }

    private Snapshot load(long v) {
        Snapshot s = new Snapshot(v);
        var cfgRows = jdbc.queryForList("select * from business_configuration where active = true order by revision desc limit 1");
        if (cfgRows.isEmpty()) {
            s.config = new Config(0, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 10), BigDecimal.valueOf(20), 15, 30, 60, 30, true, 7, null, null);
        } else {
            var c = cfgRows.get(0);
            s.config = new Config((Integer) c.get("revision"), d((Date) c.get("reference_date")), d((Date) c.get("interval_start")), d((Date) c.get("interval_end")),
                    (BigDecimal) c.get("short_hours"), (Integer) c.get("warning_short_days"), (Integer) c.get("warning_long_days"), (Integer) c.get("warning_cert_days"),
                    (Integer) c.get("initial_deadline_days"), (Boolean) c.get("at_risk_counts_as_compliant"), (Integer) c.get("reminder_days"),
                    (String) c.get("training_approver_email"), (String) c.get("finance_approver_email"));
        }
        jdbc.query("select alias, employee_id from employee_alias", rs -> { s.alias.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add((UUID) rs.getObject(2)); });

        List<Emp> raw = jdbc.query("select * from employee order by source_row nulls last, full_name", (rs, i) -> new Emp((UUID) rs.getObject("id"), rs.getString("full_name"), rs.getString("employee_type"),
                rs.getString("internal_code"), rs.getString("external_code"), rs.getString("business_unit"), rs.getString("other_bu"), rs.getString("team"), rs.getString("role"), rs.getString("job_title"),
                rs.getString("email"), rs.getString("email_klx"), rs.getString("manager_email"), rs.getString("manager_name"), d(rs.getDate("entry_date")), d(rs.getDate("internalization_date")),
                d(rs.getDate("leave_date")), rs.getBoolean("is_active"), rs.getString("ifcam_external_id"), rs.getString("gender"), d(rs.getDate("birth_date")), null));
        Map<UUID, UUID> mgr = new HashMap<>();
        for (Emp e : raw) {
            if (e.managerEmail() == null) continue;
            Set<UUID> m = s.alias.get(e.managerEmail().toLowerCase());
            if (m == null || m.size() != 1) continue;               // external or unresolved managers never grant access
            UUID mid = m.iterator().next();
            if (mid.equals(e.id())) { s.graphDiagnostics.add("SELF_MANAGER:" + e.display()); continue; }
            mgr.put(e.id(), mid);
        }
        // break cycles: walk each chain, remove the edge that closes a loop
        for (UUID start : new ArrayList<>(mgr.keySet())) {
            Set<UUID> seen = new HashSet<>(); UUID cur = start;
            while (cur != null && mgr.containsKey(cur)) {
                if (!seen.add(cur)) { s.graphDiagnostics.add("MANAGER_CYCLE:" + cur); mgr.remove(cur); break; }
                cur = mgr.get(cur);
            }
        }
        for (Emp e : raw) {
            Emp x = e.withManager(mgr.get(e.id()));
            s.employees.put(x.id(), x);
            if (x.managerId() != null) s.reports.computeIfAbsent(x.managerId(), k -> new ArrayList<>()).add(x.id());
        }

        jdbc.query("select * from course order by course_id", rs -> { s.courses.put(rs.getString("course_id"), new Course(rs.getString("course_id"), rs.getString("provider"), rs.getString("provider_content_id"),
                rs.getString("title"), rs.getString("category"), rs.getBigDecimal("duration_hours"), rs.getBigDecimal("cost_eur"), rs.getBoolean("active"), rs.getString("external_url"), rs.getInt("version"), rs.getBoolean("suspended"))); });
        jdbc.query("select * from learning_activity", rs -> { s.activities.add(new Activity((UUID) rs.getObject("id"), rs.getString("provider"), (UUID) rs.getObject("employee_id"), rs.getString("course_id"),
                rs.getString("provider_content_id"), rs.getString("content_name"), rs.getBigDecimal("progress"), rs.getBoolean("completed"), d(rs.getDate("completion_date")), d(rs.getDate("activity_date")),
                d(rs.getDate("registration_end")), rs.getBigDecimal("hours"), rs.getString("request_id"), rs.getString("source_file"), rs.getInt("source_row"))); });
        jdbc.query("select * from training_assignment order by assigned_date, source_id", rs -> { s.assignments.add(new Assignment((UUID) rs.getObject("id"), rs.getString("source_id"), (UUID) rs.getObject("employee_id"),
                rs.getString("course_id"), rs.getString("type"), d(rs.getDate("assigned_date")), d(rs.getDate("target_date")), rs.getString("state"), rs.getString("actor"))); });

        Map<String, List<Decision>> decs = new HashMap<>();
        jdbc.query("select * from approval_decision order by request_id, sequence", rs -> { decs.computeIfAbsent(rs.getString("request_id"), k -> new ArrayList<>()).add(new Decision(rs.getString("request_id"),
                rs.getInt("sequence"), rs.getString("role"), rs.getString("decision"), d(rs.getDate("decision_date")), (UUID) rs.getObject("actor_employee_id"), rs.getString("comment"), (UUID) rs.getObject("on_behalf_of"))); });
        jdbc.query("select * from training_request order by request_date, request_id", rs -> { String id = rs.getString("request_id"); s.requests.put(id, new Request((UUID) rs.getObject("id"), id, (UUID) rs.getObject("employee_id"),
                rs.getString("course_id"), rs.getString("certification_id"), d(rs.getDate("request_date")), rs.getBigDecimal("cost_eur"), rs.getBigDecimal("duration_hours"), rs.getString("justification"),
                rs.getString("cost_center"), rs.getString("state"), rs.getString("current_stage"), rs.getBoolean("paid"), rs.getInt("version"), decs.getOrDefault(id, List.of()))); });
        jdbc.query("select * from certification order by cert_id", rs -> { s.certs.add(new Cert((UUID) rs.getObject("id"), rs.getString("cert_id"), (UUID) rs.getObject("employee_id"), rs.getString("name"), rs.getString("issuer"),
                d(rs.getDate("obtained_date")), d(rs.getDate("expiration_date")), rs.getBoolean("role_relevant"), rs.getString("validation_state"), rs.getString("evidence_reference"), d(rs.getDate("validated_at")), rs.getString("renews_cert_id"))); });
        jdbc.query("select bu, structure_id from ifcam_structure", rs -> { s.structure.put(rs.getString(1), rs.getString(2)); });
        jdbc.query("select target_group, codes from pifor_group", rs -> { s.piforGroupCodes.put(rs.getString(1), rs.getString(2)); });
        jdbc.query("select * from pifor_mapping order by pifor_code", rs -> { s.piforCourse.put(rs.getString("pifor_code"), rs.getString("course_id")); s.piforDays.put(rs.getString("pifor_code"), rs.getInt("initial_deadline_days")); });
        jdbc.query("select * from learning_path_module order by path_id, sequence", rs -> { s.pathModules.add(new PathModule(rs.getString("path_id"), rs.getString("module_id"), rs.getString("course_id"), rs.getBoolean("mandatory"), rs.getInt("sequence"))); });
        jdbc.query("select path_id, name from learning_path order by path_id", rs -> { s.pathNames.put(rs.getString(1), rs.getString(2)); });
        jdbc.query("select * from learning_path_assignment order by assignment_id", rs -> { s.pathAssignments.add(new PathAssign(rs.getString("assignment_id"), (UUID) rs.getObject("employee_id"), rs.getString("path_id"), d(rs.getDate("assigned_date")), d(rs.getDate("target_date")))); });
        jdbc.query("select * from platform_access order by access_id", rs -> { s.access.add(new Access(rs.getString("access_id"), (UUID) rs.getObject("employee_id"), rs.getString("provider"), rs.getString("state"), d(rs.getDate("renewal_date")))); });
        // Nobody can decide at the Manager stage when the requester has no active manager, so the request waits for Training instead of forever.
        LocalDate refDay = s.config == null ? null : s.config.referenceDate();
        if (refDay != null) for (var en : new ArrayList<>(s.requests.entrySet())) {
            Request r = en.getValue();
            if ("PENDING".equals(r.state()) && "MANAGER".equals(r.stage()) && !hasActiveManager(s, r.employeeId(), refDay))
                en.setValue(new Request(r.id(), r.requestId(), r.employeeId(), r.courseId(), r.certificationId(), r.date(), r.cost(), r.hours(), r.justification(), r.costCenter(), r.state(), "TRAINING", r.paid(), r.version(), r.decisions()));
        }
        return s;
    }
}
