package com.klx.learninghub.domain;

import com.klx.learninghub.ai.ToolGateway;
import com.klx.learninghub.common.AuditService;
import com.klx.learninghub.domain.Model.Activity;
import com.klx.learninghub.domain.Model.Assignment;
import com.klx.learninghub.domain.Model.Cert;
import com.klx.learninghub.domain.Model.Config;
import com.klx.learninghub.domain.Model.Course;
import com.klx.learninghub.domain.Model.Emp;
import com.klx.learninghub.security.Caller;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolGatewayTrainingTest {
    private static final LocalDate REFERENCE_DATE = LocalDate.of(2026, 12, 10);
    private final UUID employee = UUID.randomUUID();
    private final UUID colleague = UUID.randomUUID();
    private final Caller caller = new Caller(UUID.randomUUID(), employee, UUID.randomUUID(), "EMPLOYEE");
    private final Snapshot snapshot = new Snapshot(1);
    private final ToolGateway gateway;

    ToolGatewayTrainingTest() {
        snapshot.config = new Config(1, REFERENCE_DATE, REFERENCE_DATE.minusYears(1), REFERENCE_DATE,
                BigDecimal.valueOf(20), 15, 30, 60, 30, true, 7, null, null);
        snapshot.employees.put(employee, person(employee));
        snapshot.employees.put(colleague, person(colleague));
        DataService data = new DataService(null) {
            @Override
            public Snapshot get() {
                return snapshot;
            }
        };
        AuditService audit = new AuditService(null) {
            @Override
            public void record(Caller caller, String action, String entityType, String entityId, String outcome,
                               Object before, Object after, String sourceRef) {
            }
        };
        gateway = new ToolGateway(data, new ScopeService(data, audit), new ComplianceEngine(),
                null, null, null, audit);
    }

    @Test
    void reportsOwnAtRiskTrainingInDeadlineOrderAndCountsCoursesBeyondLimit() {
        assign(employee, "short-boundary", 15, 2);
        assign(employee, "due-today", 0, 2);
        assign(employee, "long-boundary", 30, 21);
        assign(employee, "outside-short-window", 16, 2);
        assign(employee, "overdue", -1, 2);
        assign(employee, "completed", 2, 2);
        snapshot.activities.add(new Activity(UUID.randomUUID(), "Test", employee, "completed", null, null,
                BigDecimal.valueOf(100), true, REFERENCE_DATE, REFERENCE_DATE, null, null, null, null, 0));
        assign(colleague, "colleague-private", 1, 2);
        addAtRiskCertification();

        var result = gateway.call(caller, "get_my_pending_training", Map.of("query", "at_risk", "limit", 2));

        assertEquals(REFERENCE_DATE, result.referenceDate());
        assertEquals(List.of("obligation:" + employee + ":C:due-today", "obligation:" + employee + ":C:short-boundary"),
                result.evidenceIds());
        assertEquals(List.of(
                Map.of("id", "due-today", "title", "due-today", "deadline", "2026-12-10"),
                Map.of("id", "short-boundary", "title", "short-boundary", "deadline", "2026-12-25")
        ), result.data());
        assertTrue(result.summary().startsWith("You have 3 mandatory training courses at risk."));
        assertTrue(result.summary().contains("\"due-today\" (due 2026-12-10)"));
    }

    @Test
    void leavesOrdinaryPendingTrainingAndCertificationQueriesSeparate() {
        assign(employee, "not-due-soon", 18, 2);
        assign(colleague, "colleague-private", 1, 2);
        addAtRiskCertification();

        var atRisk = gateway.call(caller, "get_my_pending_training", Map.of("query", "at_risk"));

        assertEquals("You have no mandatory training at risk.", atRisk.summary());
        assertEquals(List.of(), atRisk.evidenceIds());
        assertEquals(List.of("obligation:" + employee + ":C:not-due-soon"),
                gateway.call(caller, "get_my_pending_training", Map.of()).evidenceIds());
        assertEquals(List.of("certification:owned-certificate"),
                gateway.call(caller, "get_my_certifications", Map.of("query", "at_risk")).evidenceIds());
    }

    private void assign(UUID owner, String courseId, int daysUntilDue, int durationHours) {
        snapshot.courses.put(courseId, new Course(courseId, "Test", null, courseId, "Test",
                BigDecimal.valueOf(durationHours), BigDecimal.ZERO, true, null, 1));
        snapshot.assignments.add(new Assignment(UUID.randomUUID(), null, owner, courseId, "MANDATORY",
                REFERENCE_DATE.minusDays(60), REFERENCE_DATE.plusDays(daysUntilDue), "ACTIVE", null));
    }

    private void addAtRiskCertification() {
        snapshot.certs.add(new Cert(UUID.randomUUID(), "owned-certificate", employee, "Owned certificate", "Test issuer",
                REFERENCE_DATE.minusYears(1), REFERENCE_DATE.plusDays(2), true, "VALIDATED", null,
                REFERENCE_DATE.minusDays(1), null));
    }

    private static Emp person(UUID id) {
        return new Emp(id, "Employee", "Internal", null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, true, null, null, null, null);
    }
}
