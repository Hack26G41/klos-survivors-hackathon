package com.klx.learninghub.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TrendCountTest {
    @Test void countsOnlyCountedStatuses() {
        var c = new TrendService.Count(0, 0, 0, 0).add(ComplianceEngine.COMPLIANT).add(ComplianceEngine.AT_RISK).add(ComplianceEngine.NON_COMPLIANT).add(ComplianceEngine.UNRESOLVED).add(ComplianceEngine.NOT_APPLICABLE);
        assertEquals(3, c.employees());
        assertEquals(1, c.compliant()); assertEquals(1, c.atRisk()); assertEquals(1, c.nonCompliant());
        assertEquals(33.3, c.view().get("compliantPct"));
    }

    @Test void emptyScopeHasNoPercentage() { assertNull(new TrendService.Count(0, 0, 0, 0).view().get("compliantPct")); }
}
