package com.klx.learninghub.ai;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class UnderstandTest {
    private static final LocalDate REF = LocalDate.of(2026, 12, 10);
    private static final Set<String> BUS = Set.of("LCL", "CAGIP");

    private static Understand.Parsed parse(String role, String q) { return Understand.parse(role, q, Understand.Memory.EMPTY, REF, BUS); }
    private static void intent(String role, String expected, String... questions) {
        for (String q : questions) {
            var p = parse(role, q);
            assertNotNull(p, role + ": " + q);
            assertEquals(expected, p.intent(), role + ": " + q);
        }
    }

    @Test void everyVocabularyLoads() { assertTrue(Lang.has("withdraw my request", "CANCEL")); assertEquals(-1, Lang.ordinal("the last one")); }

    @Test void employeeRequestsOneCourseHoweverItIsPhrased() {
        intent("EMPLOYEE", "REQUEST_COURSE", "Please request Docker for me", "Can I enrol in Python?", "I want a course on Java", "Je voudrais suivre une formation Python", "Quero fazer um curso de Java");
        assertEquals("python", parse("EMPLOYEE", "Can I enrol in Python?").arg("topic"));
    }

    @Test void employeeListsAndWithdrawsOwnRequests() {
        intent("EMPLOYEE", "MY_REQUESTS", "show my requests", "shwo my requets", "Quero ver os meus pedidos", "Montre mes demandes", "what is the status of R055?");
        intent("EMPLOYEE", "WITHDRAW", "withdraw my last request", "cancel R055", "annuler ma demande", "cancelar o meu pedido");
        assertEquals(List.of("R055"), parse("EMPLOYEE", "cancel r55").args().get("requestIds"));
        assertEquals("", parse("EMPLOYEE", "withdraw my last request").arg("topic"));
    }

    @Test void employeeOtherIntents() {
        intent("EMPLOYEE", "GREETING", "hello", "bonjour", "olá");
        intent("EMPLOYEE", "SET_REMINDER", "remind me 10 days before my next deadline", "rappelle-moi une semaine avant l'échéance");
        intent("EMPLOYEE", "GOAL_PLAN", "I want to move into data analysis");
        intent("EMPLOYEE", "CERTS", "my certifications");
        intent("EMPLOYEE", "MISSING", "Which mandatory trainings am I missing?", "Quelles formations obligatoires me manquent ?");
        intent("EMPLOYEE", "WHY_STATUS", "why am I non-compliant?", "pourquoi suis-je non conforme ?");
        intent("EMPLOYEE", "SWITCH_ROLE", "show me my team");
        assertEquals("10", parse("EMPLOYEE", "remind me 10 days before my next deadline").arg("daysBefore"));
    }

    @Test void managerApprovalsNeverGuessAndAskForAReason() {
        intent("MANAGER", "APPROVALS", "what's waiting for my approval?");
        intent("MANAGER", "APPROVE", "approve R088", "aprovar R088");
        intent("MANAGER", "REJECT", "reject R088 because the budget is frozen");
        assertEquals("the budget is frozen", parse("MANAGER", "reject R088 because the budget is frozen").arg("reason"));
        var memory = new Understand.Memory(List.of("R088"), List.of(), "REJECT", null, null, "REJECT:R088");
        var next = Understand.parse("MANAGER", "budget is frozen until January", memory, REF, BUS);
        assertEquals("REJECT", next.intent());
        assertEquals(List.of("R088"), next.args().get("requestIds"));
    }

    @Test void managerTeamQuestionsInThreeLanguages() {
        intent("MANAGER", "TEAM_STATUS", "how is my team doing?", "Como está a minha equipa?");
        intent("MANAGER", "TEAM_OVERDUE", "Qui est en retard dans mon équipe ?");
        intent("MANAGER", "TEAM_NEEDS", "what does my team need most?");
        intent("MANAGER", "ASSIGN", "assign Python to my team");
        intent("MANAGER", "DELEGATE", "delegate my approvals until Friday");
        intent("MANAGER", "SWITCH_ROLE", "show me the budget", "show my training");
        assertEquals("python", parse("MANAGER", "assign Python to my team").arg("topic"));
    }

    @Test void trainingQuestions() {
        intent("TRAINING", "BU_RANK", "Which business units have the lowest compliance?");
        intent("TRAINING", "COMPLIANCE_BREAKDOWN", "compliance by course");
        intent("TRAINING", "REMIND_BU", "remind everyone in LCL who is overdue");
        intent("TRAINING", "CREATE_COURSE", "add course \"Kubernetes Basics\", provider LinkedIn");
        intent("TRAINING", "AUDIT_REQUEST", "who approved R055?");
        intent("TRAINING", "WHATIF", "what changes if the reference date moves to 2027-01-15?");
        assertEquals("2027-01-15", parse("TRAINING", "what changes if the reference date moves to 2027-01-15?").arg("date"));
        var memory = new Understand.Memory(List.of(), List.of(), "COMPLIANCE_BREAKDOWN", null, null, null);
        assertEquals("LCL", Understand.parse("TRAINING", "and for LCL?", memory, REF, BUS).arg("bu"));
    }

    @Test void financeQuestions() {
        intent("FINANCE", "BUDGET", "what's the budget status?");
        intent("FINANCE", "SPEND_PROVIDER", "spend by provider");
        intent("FINANCE", "HISTORY", "last month approvals");
        intent("FINANCE", "ANOMALIES", "any cost anomalies?");
        intent("FINANCE", "SWITCH_ROLE", "show my training");
    }

    @Test void memoryResolvesTheSecond() {
        var memory = new Understand.Memory(List.of("R010", "R020"), List.of(), "APPROVALS", null, null, null);
        assertEquals(List.of("R020"), Understand.parse("MANAGER", "approve the second", memory, REF, BUS).args().get("requestIds"));
    }

    @Test void languageAndRequestNumbers() {
        assertEquals("fr", Lang.detect("Quelles sont mes formations ?"));
        assertEquals("pt", Lang.detect("Quais são os meus pedidos?"));
        assertEquals("en", Lang.detect("show my requests"));
        assertEquals(List.of("R070", "R005"), Lang.requestIds("approve R070 and r-05"));
    }
}
