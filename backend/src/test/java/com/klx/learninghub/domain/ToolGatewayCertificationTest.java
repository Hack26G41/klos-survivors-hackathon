package com.klx.learninghub.domain;

import com.klx.learninghub.ai.ToolGateway;
import com.klx.learninghub.common.ApiException;
import com.klx.learninghub.common.AuditService;
import com.klx.learninghub.domain.Model.Cert;
import com.klx.learninghub.domain.Model.Config;
import com.klx.learninghub.domain.Model.Emp;
import com.klx.learninghub.security.Caller;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolGatewayCertificationTest {
    private static final LocalDate REFERENCE_DATE = LocalDate.of(2026, 12, 10);
    private final UUID employee = UUID.randomUUID();
    private final UUID colleague = UUID.randomUUID();
    private final Snapshot snapshot = new Snapshot(1);
    private final ToolGateway gateway;

    ToolGatewayCertificationTest() {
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
    void showsOnlyOwnCurrentAtRiskCertificationsInExpiryOrder() {
        snapshot.certs.addAll(List.of(
                certificate("warning-boundary", employee, 60, true, "VALIDATED", null),
                certificate("due-today", employee, 0, true, "VALIDATED", null),
                certificate("expired", employee, -1, true, "VALIDATED", null),
                certificate("outside-window", employee, 61, true, "VALIDATED", null),
                certificate("pending", employee, 3, true, "PENDING", null),
                certificate("irrelevant", employee, 3, false, "VALIDATED", null),
                certificate("superseded", employee, 12, true, "VALIDATED", null),
                certificate("replacement", employee, 300, true, "VALIDATED", "superseded"),
                certificate("colleague-private", colleague, 1, true, "VALIDATED", null)));

        var result = gateway.call(caller("EMPLOYEE"), "get_my_certifications", Map.of("query", "at_risk"));

        assertEquals(REFERENCE_DATE, result.referenceDate());
        assertEquals(List.of("certification:due-today", "certification:warning-boundary"), result.evidenceIds());
        assertEquals(List.of(
                Map.of("id", "due-today", "name", "due-today", "expirationDate", "2026-12-10"),
                Map.of("id", "warning-boundary", "name", "warning-boundary", "expirationDate", "2027-02-08")
        ), result.data());
        assertTrue(result.summary().contains("\"due-today\" (expires 2026-12-10)"));
    }

    @Test
    void keepsOrdinaryCertificationReadsAndRejectsAnEmployeeOverride() {
        snapshot.certs.addAll(List.of(
                certificate("own-pending", employee, 1, true, "PENDING", null),
                certificate("colleague-private", colleague, 1, true, "VALIDATED", null)));

        assertEquals(List.of("certification:own-pending"),
                gateway.call(caller("EMPLOYEE"), "get_my_certifications", Map.of()).evidenceIds());
        var atRisk = gateway.call(caller("EMPLOYEE"), "get_my_certifications", Map.of("query", "at_risk"));
        assertEquals(List.of(), atRisk.data());
        assertEquals("You have no certifications at risk.", atRisk.summary());
        var error = assertThrows(ApiException.class, () -> gateway.call(caller("EMPLOYEE"), "get_my_certifications",
                Map.of("query", "at_risk", "employeeId", colleague.toString())));
        assertEquals("INVALID_INPUT", error.code);
    }

    private Caller caller(String role) {
        return new Caller(UUID.randomUUID(), employee, UUID.randomUUID(), role);
    }

    private static Emp person(UUID id) {
        return new Emp(id, "Employee", "Internal", null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, true, null, null, null, null);
    }

    private static Cert certificate(String id, UUID owner, int daysUntilExpiry, boolean relevant,
                                    String state, String renews) {
        return new Cert(UUID.randomUUID(), id, owner, id, "Test issuer", REFERENCE_DATE.minusYears(1),
                REFERENCE_DATE.plusDays(daysUntilExpiry), relevant, state, "private evidence",
                REFERENCE_DATE.minusDays(1), renews);
    }
}
