package com.klx.learninghub;

import com.klx.learninghub.domain.ComplianceEngine;
import com.klx.learninghub.importer.Sources;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Boundary cases for the functional-rules the acceptance cases depend on (FD: due today is At Risk, not overdue). */
class DomainRulesTest {
    private static final LocalDate REF = LocalDate.of(2026, 12, 10);

    @Test void dueTodayIsAtRiskNotOverdue() {
        var r = ComplianceEngine.statusOf(REF, null, null, REF, 15);
        assertEquals("NOT_STARTED", r[0]);
        assertEquals(ComplianceEngine.AT_RISK, r[1]);
    }

    @Test void dueYesterdayIsNonCompliant() {
        var r = ComplianceEngine.statusOf(REF.minusDays(1), null, null, REF, 15);
        assertEquals("NOT_COMPLETED", r[0]);
        assertEquals(ComplianceEngine.NON_COMPLIANT, r[1]);
    }

    @Test void warningWindowStartsExactlyNDaysBefore() {
        assertEquals(ComplianceEngine.AT_RISK, ComplianceEngine.statusOf(REF.plusDays(15), null, null, REF, 15)[1]);
        assertEquals(ComplianceEngine.COMPLIANT, ComplianceEngine.statusOf(REF.plusDays(16), null, null, REF, 15)[1]);
    }

    @Test void completionOnTheDeadlineDayIsCompliant() {
        var r = ComplianceEngine.statusOf(REF, REF, null, REF, 15);
        assertEquals("COMPLETED", r[0]);
        assertEquals(ComplianceEngine.COMPLIANT, r[1]);
    }

    @Test void lateCompletionAfterDeadlineIsStillCompleted() {
        var r = ComplianceEngine.statusOf(REF.minusDays(30), REF.minusDays(1), null, REF, 15);
        assertEquals(ComplianceEngine.COMPLIANT, r[1]);
    }

    @Test void completionInTheFutureDoesNotCount() {
        var r = ComplianceEngine.statusOf(REF.minusDays(5), REF.plusDays(1), null, REF, 15);
        assertEquals(ComplianceEngine.NON_COMPLIANT, r[1]);
    }

    @Test void progressMarksInProgress() {
        assertEquals("IN_PROGRESS", ComplianceEngine.statusOf(REF.plusDays(90), null, new BigDecimal("0.4"), REF, 30)[0]);
        assertEquals("NOT_STARTED", ComplianceEngine.statusOf(REF.plusDays(90), null, BigDecimal.ZERO, REF, 30)[0]);
    }

    @Test void piforRulesAreFirstMatchByPriority() {
        assertEquals("KLx-ext CACIB", ComplianceEngine.piforGroup("KLx_Ext", "CACIB", "Consultant"));
        assertEquals("KLx-ext (W/o CACIB)", ComplianceEngine.piforGroup("KLx_Ext", "LCL", "Consultant"));
        assertNull(ComplianceEngine.piforGroup("Unknown", "LCL", "Consultant"));
    }

    @Test void daysUntilHandlesMissingDeadline() {
        assertEquals(Long.MAX_VALUE, ComplianceEngine.daysUntil(REF, null));
        assertEquals(-1, ComplianceEngine.daysUntil(REF, REF.minusDays(1)));
    }

    @Test void frenchAndUsDatesParse() {
        assertEquals(LocalDate.of(2026, 11, 6), Sources.fr("06/11/2026"));
        assertEquals(LocalDate.of(2026, 11, 6), Sources.fr("6/11/2026"));
        assertNull(Sources.fr(""));
    }

    @Test void emailIsNormalised() {
        assertEquals("a.b@example.invalid", Sources.email("  A.B@Example.INVALID "));
        assertNull(Sources.email("  "));
    }
}
