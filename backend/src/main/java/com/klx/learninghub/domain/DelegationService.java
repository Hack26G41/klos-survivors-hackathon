package com.klx.learninghub.domain;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/** Approval delegation while a manager is away. Dates are real calendar dates (not the demo reference date). */
@Service
public class DelegationService {
    private final JdbcTemplate jdbc;
    public DelegationService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Managers whose approvals this person may currently decide on their behalf. */
    public Set<UUID> delegatedManagers(UUID delegate) { return delegatedManagers(delegate, LocalDate.now()); }
    public Set<UUID> delegatedManagers(UUID delegate, LocalDate today) {
        return new LinkedHashSet<>(jdbc.queryForList("select delegator_employee_id from delegation where delegate_employee_id = ? and role = 'MANAGER' and revoked_at is null and ? between from_date and to_date", UUID.class, delegate, today));
    }
    /** People currently holding a delegation from this manager. */
    public List<UUID> activeDelegates(UUID manager) {
        return jdbc.queryForList("select delegate_employee_id from delegation where delegator_employee_id = ? and role = 'MANAGER' and revoked_at is null and ? between from_date and to_date", UUID.class, manager, LocalDate.now());
    }
}
