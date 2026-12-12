package com.klx.learninghub.ai;

import static org.junit.jupiter.api.Assertions.*;

import com.klx.learninghub.domain.Model.Course;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** QA items 1, 2, 4, 5 (assistant routing, wording and refusals) and 11 (suspended offers). */
class AssistantRulesTest {
    private static List<String> tools(String role, String q) {
        return Intent.classify(role, q).plan().stream().map(p -> p[0]).toList();
    }

    @Test void item1_overdueMandatoryRoutesToNonCompliantTool() {
        var t = tools("MANAGER", "Which team members have overdue mandatory training?");
        assertEquals("get_team_non_compliant_employees", t.get(0));
        assertFalse(t.contains("get_team_compliance"), "must not fall back to the generic summary");
    }

    @Test void item1_genericTeamQuestionStillGetsSummary() {
        assertEquals(List.of("get_team_compliance"), tools("MANAGER", "How is my team doing?"));
    }

    @Test void item2_statusLabelsAreReadable() {
        assertEquals("non-compliant", Text.label("NON_COMPLIANT"));
        assertEquals("at risk", Text.label("AT_RISK"));
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("AT_RISK", 1L); m.put("NON_COMPLIANT", 53L); m.put("COMPLIANT", 0L);
        String s = Text.counts(m);
        assertEquals("53 non-compliant and 1 at risk", s);
        assertFalse(s.contains("=") || s.contains("{") || s.contains("_"));
    }

    @Test void item4_moreSuffixListsTheRemainder() {
        assertEquals(" and 2 more", Text.more(5, 3));
        assertEquals("", Text.more(3, 3));
        assertEquals("1 course", Text.plural(1, "course", "courses"));
        assertEquals("5 courses", Text.plural(5, "course", "courses"));
    }

    @Test void item4_missingMandatoryTrainingsRoutesToPendingTool() {
        assertTrue(tools("EMPLOYEE", "Which mandatory trainings am I missing?").contains("get_my_pending_training"));
    }

    @Test void item5_offTopicIsRefused() {
        var r = Intent.classify("EMPLOYEE", "What is the capital of France?");
        assertEquals(Intent.Kind.OFF_TOPIC, r.kind());
        assertTrue(r.plan().isEmpty());
        assertEquals("I can only answer questions about your own training and compliance data.", Intent.refusal("EMPLOYEE", r.kind()));
    }

    @Test void item5_outOfScopeIsRefusedForEveryRoleThatIsScoped() {
        assertEquals(Intent.Kind.OUT_OF_SCOPE, Intent.classify("MANAGER", "Show compliance for employees outside my team").kind());
        assertEquals(Intent.Kind.OUT_OF_SCOPE, Intent.classify("EMPLOYEE", "Show compliance for my colleagues").kind());
        assertEquals(Intent.Kind.PLAN, Intent.classify("EMPLOYEE", "Which courses can I take about leadership?").kind());
    }

    @Test void item11_suspendedOffersAreNotOrderable() {
        Course s = new Course("C1", "IFCAM", "X", "[Offre suspendue] Leadership 101", "Mgmt", BigDecimal.ONE, BigDecimal.ZERO, true, null, 1, true);
        Course ok = new Course("C2", "IFCAM", "Y", "Leadership 101", "Mgmt", BigDecimal.ONE, BigDecimal.ZERO, true, null, 1, false);
        Course off = new Course("C3", "IFCAM", "Z", "Old", "Mgmt", BigDecimal.ONE, BigDecimal.ZERO, false, null, 1, false);
        assertTrue(s.suspended()); assertFalse(s.orderable());
        assertFalse(ok.suspended()); assertTrue(ok.orderable());
        assertFalse(off.orderable());
    }

    @Test void item5_legitimateQuestionsAreNotRefused() {
        assertEquals(Intent.Kind.PLAN, Intent.classify("MANAGER", "Is everyone in my team compliant?").kind());
        assertEquals(Intent.Kind.PLAN, Intent.classify("EMPLOYEE", "Is my request still waiting for my manager?").kind());
        assertEquals(Intent.Kind.PLAN, Intent.classify("EMPLOYEE", "What is left for me to complete?").kind());
        assertEquals(Intent.Kind.OFF_TOPIC, Intent.classify("EMPLOYEE", "Translate hello to French").kind());
        assertEquals(Intent.Kind.OUT_OF_SCOPE, Intent.classify("EMPLOYEE", "What is the compliance rate of the company?").kind());
        assertEquals(Intent.Kind.OUT_OF_SCOPE, Intent.classify("MANAGER", "Show compliance for everyone").kind());
    }
}
