package com.klx.learninghub.common;

import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Append-only audit trail. The runtime never updates or deletes audit rows. */
@Service
public class AuditService {
    private final JdbcTemplate jdbc;
    public AuditService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void record(Caller c, String action, String entityType, String entityId, String outcome, Object before, Object after, String sourceRef) {
        jdbc.update("insert into audit_event(actor_employee_id, actor_role, action, entity_type, entity_id, outcome, correlation_id, before_json, after_json, source_ref) values (?,?,?,?,?,?,?,?::jsonb,?::jsonb,?)",
                c == null ? null : c.employeeId(), c == null ? "SYSTEM" : c.role(), action, entityType, entityId, outcome,
                UUID.randomUUID().toString(), before == null ? null : Json.write(before), after == null ? null : Json.write(after), sourceRef);
    }
    public void record(Caller c, String action, String entityType, String entityId, Object before, Object after) {
        record(c, action, entityType, entityId, "OK", before, after, null);
    }
    public void deny(Caller c, String action, String entityType, String entityId) {
        record(c, action, entityType, entityId, "DENIED", null, null, null);
    }
}
