package com.klx.learninghub.domain;

import com.klx.learninghub.common.ApiException;
import com.klx.learninghub.common.AuditService;
import com.klx.learninghub.domain.Model.Emp;
import com.klx.learninghub.security.Caller;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Single authority for data scope. REST controllers, exports, notifications and the assistant tools all use
 * this class, so an AI answer can never disclose more than the dashboard would.
 * Employee: self. Manager: current HR direct reports. Training: company. Finance: none (paid workflow only).
 */
@Service
public class ScopeService {
    private final DataService data; private final AuditService audit;
    public ScopeService(DataService data, AuditService audit) { this.data = data; this.audit = audit; }

    /** Employees whose learning data the caller may read. */
    public Set<UUID> visible(Caller c) {
        Snapshot s = data.get();
        return switch (c.role()) {
            case "EMPLOYEE" -> Set.of(c.employeeId());
            case "MANAGER" -> new LinkedHashSet<>(s.directReports(c.employeeId()));
            case "TRAINING" -> new LinkedHashSet<>(s.employees.keySet());
            default -> Set.of();
        };
    }

    /** Visible people who are active at the reference date. Dashboards, lists defaults and the assistant all count this set. */
    public Set<UUID> activeVisible(Caller c) {
        Snapshot s = data.get(); java.time.LocalDate ref = s.config.referenceDate();
        Set<UUID> out = new LinkedHashSet<>();
        for (UUID id : visible(c)) { Emp e = s.emp(id); if (e != null && e.active(ref)) out.add(id); }
        return out;
    }

    public boolean canSee(Caller c, UUID employeeId) {
        return switch (c.role()) {
            case "EMPLOYEE" -> c.employeeId().equals(employeeId);
            case "MANAGER" -> data.get().isDirectReport(c.employeeId(), employeeId);
            case "TRAINING" -> data.get().employees.containsKey(employeeId);
            default -> false;
        };
    }

    /** Foreign or non-visible objects return a scope-safe 404 and the denial is audited. */
    public Emp requireVisible(Caller c, UUID employeeId) {
        if (!canSee(c, employeeId)) { audit.deny(c, "READ_DENIED", "employee", String.valueOf(employeeId)); throw ApiException.notFound(); }
        return data.get().emp(employeeId);
    }

    public UUID parse(String id) {
        try { return UUID.fromString(id); } catch (Exception e) { throw ApiException.notFound(); }
    }
}
