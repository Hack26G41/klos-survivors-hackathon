package com.klx.learninghub.career;

import com.klx.learninghub.ai.Understand;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The skills map and the rules built on it, without a database: the constructor only reads career/framework.json. */
class CareerServiceTest {
    private final CareerService career = new CareerService(null, null, null, null, null, null);
    private final CareerService.Assumptions defaults = new CareerService.Assumptions(0.6, 0.8, 0.1);

    @Test void frameworkLoadsAndEveryNextStepExists() {
        assertTrue(career.positions.size() >= 15);
        for (var p : career.positions.values()) {
            assertFalse(p.skills().isEmpty(), p.id());
            for (String n : p.next()) assertNotNull(career.position(n), p.id() + " -> " + n);
        }
    }

    @Test void seniorityImpliesAllHalfOrNoneOfThePositionSkills() {
        var dev = career.position("developer");
        assertEquals(dev.skills(), career.impliedSkills(dev, "Senior"));
        assertEquals(dev.skills().subList(0, dev.skills().size() / 2), career.impliedSkills(dev, "Expér."));
        assertEquals(List.of(), career.impliedSkills(dev, "Junior"));
        assertEquals(List.of(), career.impliedSkills(dev, null));
        assertEquals(List.of(), career.impliedSkills(null, "Senior"));
    }

    @Test void positionsAndSkillsAreFoundInQuestions() {
        assertEquals("tech-lead", career.findPosition("I want to become a Tech Lead").id());
        assertEquals("qa-automation", career.findPosition("move into QA automation engineer").id(), "the longest match wins over QA tester");
        assertNull(career.findPosition("I want to move into project management"), "a field of study is not a position");
        assertEquals("mainframe", career.findSkill("draft a training for mainframe").id());
        assertNotEquals("ai", career.findSkill("draft a training for mentoring").id(), "'ai' inside 'training' is not the AI skill");
        assertEquals("devops", career.findSkill("create a course for docker").id());
    }

    @Test void careerPathIdsArePersonalAndStable() {
        UUID id = UUID.fromString("f320fc7c-0000-0000-0000-000000000001");
        assertEquals("CAREER-f320fc7c-tech-lead", CareerService.careerPathId(id, "tech-lead"));
    }

    @Test void signalUsesReadyPeopleBeforeHiring() {
        // 100 people, 50 seniors, target 60%: 10 more seniors. 4 ready, 3 close: promote 4, train 3, hire 3.
        var s = CareerService.recommend(100, 10, 50, 4, 3, defaults);
        assertEquals(10, s.need()); assertEquals(4, s.promote()); assertEquals(3, s.train()); assertEquals(3, s.hire());
        assertEquals("TRAIN_TO_SENIOR", s.action());
        assertEquals("HIRE_SENIORS", CareerService.recommend(100, 10, 50, 1, 1, defaults).action());
        assertEquals("PROMOTE", CareerService.recommend(100, 10, 58, 5, 0, defaults).action());
    }

    @Test void seniorHeavyGroupsWithFewJuniorsAreToldToGrowJuniors() {
        var s = CareerService.recommend(100, 3, 80, 0, 0, defaults);
        assertEquals("GROW_JUNIORS", s.action()); assertEquals(7, s.hireJuniors()); assertEquals(0, s.hire());
        assertEquals("BALANCED", CareerService.recommend(100, 15, 65, 0, 0, defaults).action());
        assertEquals("BALANCED", CareerService.recommend(0, 0, 0, 0, 0, defaults).action(), "an empty group gives no signal");
    }

    @Test void assumptionsOutsideZeroToHundredPercentAreRefused() {
        assertThrows(RuntimeException.class, () -> new CareerService.Assumptions(1.2, 0.8, 0.1));
        assertThrows(RuntimeException.class, () -> new CareerService.Assumptions(0.6, 0, 0.1));
    }

    @Test void theParserRoutesCareerOnboardingWorkforceAndDraftQuestions() {
        Understand.positionIn = t -> { var p = career.findPosition(t); return p == null ? null : p.id(); };
        Understand.skillIn = t -> { var k = career.findSkill(t); return k == null ? null : k.id(); };
        var ref = java.time.LocalDate.of(2026, 12, 10);
        assertEquals("CAREER_PLAN", Understand.parse("EMPLOYEE", "I want to become a tech lead", null, ref, java.util.Set.of()).intent());
        assertEquals("GOAL_PLAN", Understand.parse("EMPLOYEE", "I want to move into project management", null, ref, java.util.Set.of()).intent());
        assertEquals("ONBOARDING", Understand.parse("MANAGER", "onboard my new joiners", null, ref, java.util.Set.of()).intent());
        assertEquals("WORKFORCE", Understand.parse("TRAINING", "should we hire seniors or train people?", null, ref, java.util.Set.of()).intent());
        assertEquals("DRAFT_COURSE", Understand.parse("TRAINING", "draft a training for mainframe", null, ref, java.util.Set.of()).intent());
        assertEquals("CREATE_COURSE", Understand.parse("TRAINING", "add course \"Kubernetes Basics\", provider LinkedIn, category IT, 6 hours, 0 €, https://example.org/k", null, ref, java.util.Set.of()).intent());
    }
}
