package com.klx.learninghub.ai;

import com.klx.learninghub.ai.ToolGateway.ToolResult;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class AssistantBlocksTest {
    private static ToolResult res(Object data) { return new ToolResult(LocalDate.of(2026, 12, 10), "AVAILABLE", List.of("e1"), data, "summary"); }

    @Test void pendingTrainingBecomesATableWithTheSameRowsAndASourceLink() {
        var ob = new LinkedHashMap<String, Object>(); ob.put("title", "GDPR"); ob.put("deadline", "2026-12-20"); ob.put("compliance", "AT_RISK");
        var b = AssistantBlocks.Built.empty();
        AssistantBlocks.add("EMPLOYEE", "get_my_pending_training", res(List.of(ob)), b);
        assertEquals(1, b.blocks().size());
        @SuppressWarnings("unchecked") var rows = (List<Map<String, Object>>) b.blocks().get(0).get("rows");
        assertEquals("GDPR", rows.get(0).get("title")); assertEquals(1L, ((Number) b.blocks().get(0).get("total")).longValue());
        assertEquals("/employee/training", b.sources().get(0).get("route"));
    }

    @Test void statTilesCopyTheCountsAndNothingIsInvented() {
        var m = new TreeMap<String, Object>(); m.put("COMPLIANT", 3L); m.put("NON_COMPLIANT", 2L);
        var b = AssistantBlocks.Built.empty();
        AssistantBlocks.add("MANAGER", "get_team_compliance", res(m), b);
        @SuppressWarnings("unchecked") var tiles = (List<Map<String, Object>>) b.blocks().get(0).get("tiles");
        assertEquals(2, tiles.size());
        assertEquals(Set.of(3L, 2L), new HashSet<>(tiles.stream().map(t -> (Long) t.get("value")).toList()));
    }

    @Test void unavailableOrUnknownToolsAddNothing() {
        var b = AssistantBlocks.Built.empty();
        AssistantBlocks.add("EMPLOYEE", "get_my_next_deadline", new ToolResult(LocalDate.now(), "UNAVAILABLE", List.of(), null, "x"), b);
        AssistantBlocks.add("EMPLOYEE", "something_else", res(List.of()), b);
        assertTrue(b.blocks().isEmpty() && b.sources().isEmpty());
    }

    @Test void followUpsAreDeduplicatedCappedAndNeverRepeatTheQuestion() {
        var b = AssistantBlocks.Built.empty();
        for (int i = 0; i < 3; i++) { b.followUps().add(Map.of("kind", "ask", "label", "What is my next deadline?")); b.sources().add(Map.of("label", "A", "route", "/x")); }
        b.followUps().add(Map.of("kind", "ask", "label", "B")); b.followUps().add(Map.of("kind", "ask", "label", "C")); b.followUps().add(Map.of("kind", "ask", "label", "D"));
        AssistantBlocks.finish(b, "what is my next deadline?");
        assertEquals(3, b.followUps().size()); assertFalse(b.followUps().stream().anyMatch(f -> f.get("label").equals("What is my next deadline?")));
        assertEquals(1, b.sources().size());
    }

    @Test void capabilitiesAreHonestPerRole() {
        var e = AssistantBlocks.capabilities("EMPLOYEE"); var mg = AssistantBlocks.capabilities("MANAGER");
        assertEquals(Boolean.FALSE, e.get("mentions")); assertEquals(Boolean.TRUE, mg.get("mentions"));
        assertTrue(((List<?>) e.get("slashCommands")).size() == 2 && ((List<?>) mg.get("slashCommands")).size() == 3);
        assertTrue(((List<?>) e.get("cannotDo")).toString().contains("other people"));
    }

    @Test void everyStarterAndRefusalSuggestionIsInScopeForItsRole() {
        for (String role : List.of("EMPLOYEE", "MANAGER", "TRAINING")) {
            for (var group : AssistantBlocks.starters(role).values()) for (String q : group) assertEquals(Intent.Kind.PLAN, Intent.classify(role, q).kind(), role + ": " + q);
            assertEquals(2, AssistantBlocks.refusalSuggestions(role).size());
            for (String q : AssistantBlocks.refusalSuggestions(role)) assertEquals(Intent.Kind.PLAN, Intent.classify(role, q).kind(), role + ": " + q);
        }
    }

    @Test void slashCommandsMapToRealQuestions() {
        assertEquals("What is my next deadline?", AssistantBlocks.slash("EMPLOYEE", "/deadline"));
        assertNull(AssistantBlocks.slash("EMPLOYEE", "/team"));
        for (String role : List.of("MANAGER", "TRAINING")) for (String cmd : List.of("/deadline", "/missing", "/team")) assertEquals(Intent.Kind.PLAN, Intent.classify(role, AssistantBlocks.slash(role, cmd)).kind());
    }

    @Test void toolStepsHaveFriendlyLabels() {
        assertEquals("Looking up your obligations", AssistantService.toolLabel("get_my_pending_training"));
        assertEquals("get my future tool", AssistantService.toolLabel("get_my_future_tool"));
        assertEquals("What is the overall compliance rate", AssistantService.title("What is the overall compliance rate"));
        assertTrue(AssistantService.title("x".repeat(100)).length() <= 60);
    }
}
