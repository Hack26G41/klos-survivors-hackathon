package com.klx.learninghub.domain;

import com.klx.learninghub.domain.Model.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * In-application notifications. Compliance transitions are detected against the last stored state so the first
 * load (baseline) creates no retrospective notifications and unchanged recalculations create none either.
 */
@Service
public class NotificationService {
    private final JdbcTemplate jdbc; private final DataService data; private final ComplianceEngine engine;

    public NotificationService(JdbcTemplate jdbc, DataService data, ComplianceEngine engine) { this.jdbc = jdbc; this.data = data; this.engine = engine; }

    /** Stores current obligation states if none exist yet; emits nothing. */
    public void initializeBaseline() {
        Integer n = jdbc.queryForObject("select count(*) from compliance_state", Integer.class);
        if (n != null && n > 0) return;
        storeStates(engine.compute(data.get()));
    }

    private void storeStates(ComplianceResult r) {
        jdbc.update("delete from compliance_state");
        List<Object[]> rows = new ArrayList<>();
        for (Obligation o : r.obligations()) rows.add(new Object[]{o.employeeId(), o.key(), o.compliance()});
        jdbc.batchUpdate("insert into compliance_state(employee_id, obligation_key, status) values (?,?,?) on conflict do nothing", rows);
    }

    /** Re-evaluates compliance and notifies only new At Risk / Non-Compliant transitions, once per event (dedupe key). */
    public int projectTransitions() {
        Snapshot s = data.get();
        ComplianceResult r = engine.compute(s);
        Map<String, String> prev = new HashMap<>();
        jdbc.query("select employee_id, obligation_key, status from compliance_state", rs -> { prev.put(rs.getObject(1) + "|" + rs.getString(2), rs.getString(3)); });
        int created = 0;
        for (Obligation o : r.obligations()) {
            String old = prev.get(o.employeeId() + "|" + o.key());
            String now = o.compliance();
            if (now.equals(old)) continue;
            boolean worse = (now.equals(ComplianceEngine.AT_RISK) || now.equals(ComplianceEngine.NON_COMPLIANT)) && !now.equals(old)
                    && !(now.equals(ComplianceEngine.AT_RISK) && ComplianceEngine.NON_COMPLIANT.equals(old));
            if (!worse) continue;
            String key = "TRANSITION:" + o.employeeId() + ":" + o.key() + ":" + now + ":" + s.config.revision() + ":" + s.config.referenceDate();
            String title = (now.equals(ComplianceEngine.AT_RISK) ? "At risk: " : "Non-compliant: ") + o.title();
            created += notify(o.employeeId(), "EMPLOYEE", "STATUS_TRANSITION", title, "Deadline " + o.deadline(), "obligation", o.key(), key);
            UUID mgr = s.emp(o.employeeId()) == null ? null : s.emp(o.employeeId()).managerId();
            if (mgr != null) created += notify(mgr, "MANAGER", "STATUS_TRANSITION", title + " (" + s.emp(o.employeeId()).name() + ")", "Deadline " + o.deadline(), "obligation", o.key(), key);
        }
        storeStates(r);
        return created;
    }

    /** Idempotent insert: returns 1 when a row was created, 0 when the event was already delivered. */
    public int notify(UUID recipient, String role, String type, String title, String body, String resType, String resId, String dedupeKey) {
        return jdbc.update("insert into notification(recipient_employee_id, recipient_role, type, title, body, resource_type, resource_id, dedupe_key) values (?,?,?,?,?,?,?,?) on conflict do nothing",
                recipient, role, type, title, body, resType, resId, dedupeKey);
    }
}
