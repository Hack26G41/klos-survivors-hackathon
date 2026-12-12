package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

/** Manager approval delegation while away: date range + delegate, audited, revocable. */
@RestController
@RequestMapping("/api/v1/delegations")
public class DelegationController {
    private final JdbcTemplate jdbc; private final DataService data; private final AuditService audit; private final NotificationService notes;
    public DelegationController(JdbcTemplate jdbc, DataService data, AuditService audit, NotificationService notes) { this.jdbc = jdbc; this.data = data; this.audit = audit; this.notes = notes; }

    public record Body(String delegateId, LocalDate from, LocalDate to) {}

    private Map<String, Object> view(Map<String, Object> r, Snapshot s, UUID me) {
        Map<String, Object> m = new LinkedHashMap<>();
        UUID from = (UUID) r.get("delegator_employee_id"), to = (UUID) r.get("delegate_employee_id");
        LocalDate f = ((java.sql.Date) r.get("from_date")).toLocalDate(), t = ((java.sql.Date) r.get("to_date")).toLocalDate(), today = LocalDate.now();
        m.put("id", r.get("id")); m.put("delegatorId", from); m.put("delegator", s.emp(from) == null ? null : s.emp(from).name());
        m.put("delegateId", to); m.put("delegate", s.emp(to) == null ? null : s.emp(to).name());
        m.put("from", f.toString()); m.put("to", t.toString()); m.put("revoked", r.get("revoked_at") != null);
        m.put("status", r.get("revoked_at") != null ? "REVOKED" : today.isBefore(f) ? "SCHEDULED" : today.isAfter(t) ? "EXPIRED" : "ACTIVE");
        m.put("direction", from.equals(me) ? "GIVEN" : "RECEIVED");
        return m;
    }

    @GetMapping
    public List<Map<String, Object>> list(Caller c) {
        c.require("MANAGER");
        Snapshot s = data.get(); List<Map<String, Object>> out = new ArrayList<>();
        for (var r : jdbc.queryForList("select * from delegation where delegator_employee_id = ? or delegate_employee_id = ? order by from_date desc, created_at desc", c.employeeId(), c.employeeId())) out.add(view(r, s, c.employeeId()));
        return out;
    }

    /** People who hold the Manager role and could receive a delegation. */
    @GetMapping("/candidates")
    public List<Map<String, Object>> candidates(Caller c) {
        c.require("MANAGER");
        Snapshot s = data.get(); List<Map<String, Object>> out = new ArrayList<>();
        for (UUID id : jdbc.queryForList("select distinct ua.employee_id from user_account ua join user_role ur on ur.user_id = ua.id where ur.role = 'MANAGER'", UUID.class)) {
            if (id.equals(c.employeeId()) || s.emp(id) == null) continue;
            out.add(Map.of("id", id, "name", s.emp(id).name(), "team", String.valueOf(s.emp(id).team())));
        }
        out.sort(Comparator.comparing(m -> String.valueOf(m.get("name"))));
        return out;
    }

    @PostMapping
    public Map<String, Object> create(Caller c, @RequestBody Body b) {
        c.require("MANAGER");
        Map<String, String> f = new LinkedHashMap<>();
        if (b == null || b.delegateId() == null) f.put("delegateId", "required");
        if (b == null || b.from() == null) f.put("from", "required");
        if (b == null || b.to() == null) f.put("to", "required");
        if (f.isEmpty() && b.to().isBefore(b.from())) f.put("to", "before_from");
        if (f.isEmpty() && b.from().isBefore(LocalDate.now())) f.put("from", "in_the_past");
        if (f.isEmpty() && b.to().isAfter(b.from().plusDays(90))) f.put("to", "too_long");
        if (!f.isEmpty()) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Check the delegation dates and delegate", f);
        UUID dl; try { dl = UUID.fromString(b.delegateId()); } catch (Exception e) { throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Unknown delegate", Map.of("delegateId", "invalid")); }
        if (dl.equals(c.employeeId())) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "You cannot delegate to yourself", Map.of("delegateId", "self"));
        Integer isMgr = jdbc.queryForObject("select count(*) from user_account ua join user_role ur on ur.user_id = ua.id where ua.employee_id = ? and ur.role = 'MANAGER'", Integer.class, dl);
        if (isMgr == null || isMgr == 0) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "The delegate must hold the Manager role", Map.of("delegateId", "not_manager"));
        Integer overlap = jdbc.queryForObject("select count(*) from delegation where delegator_employee_id = ? and revoked_at is null and from_date <= ? and to_date >= ?", Integer.class, c.employeeId(), b.to(), b.from());
        if (overlap != null && overlap > 0) throw ApiException.conflict("DELEGATION_OVERLAP", "You already have a delegation in this period; revoke it first");
        UUID id = UUID.randomUUID();
        jdbc.update("insert into delegation(id, delegator_employee_id, delegate_employee_id, role, from_date, to_date) values (?,?,?,'MANAGER',?,?)", id, c.employeeId(), dl, b.from(), b.to());
        Snapshot s = data.get();
        notes.notify(dl, "MANAGER", "DELEGATION", "Approvals delegated to you by " + s.emp(c.employeeId()).name(), b.from() + " to " + b.to(), "delegation", id.toString(), "DELEGATION:" + id);
        audit.record(c, "DELEGATION_CREATED", "delegation", id.toString(), null, Map.of("delegate", dl.toString(), "from", b.from().toString(), "to", b.to().toString()));
        return view(jdbc.queryForMap("select * from delegation where id = ?", id), s, c.employeeId());
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> revoke(Caller c, @PathVariable String id) {
        c.require("MANAGER");
        UUID u; try { u = UUID.fromString(id); } catch (Exception e) { throw ApiException.notFound(); }
        int n = jdbc.update("update delegation set revoked_at = now() where id = ? and delegator_employee_id = ? and revoked_at is null", u, c.employeeId());
        if (n == 0) throw ApiException.notFound();
        audit.record(c, "DELEGATION_REVOKED", "delegation", id, null, Map.of("revoked", true));
        return Map.of("id", u, "revoked", true);
    }
}
