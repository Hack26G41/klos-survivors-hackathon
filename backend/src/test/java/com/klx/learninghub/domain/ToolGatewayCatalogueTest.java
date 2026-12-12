package com.klx.learninghub.domain;

import com.klx.learninghub.ai.ToolGateway;
import com.klx.learninghub.api.Views;
import com.klx.learninghub.common.AuditService;
import com.klx.learninghub.domain.Model.Config;
import com.klx.learninghub.domain.Model.Course;
import com.klx.learninghub.security.Caller;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolGatewayCatalogueTest {
    private static final String PAID_TOOL = "search_paid_training_catalogue";
    private final Snapshot snapshot = new Snapshot(1);
    private final ToolGateway gateway;

    ToolGatewayCatalogueTest() {
        LocalDate reference = LocalDate.of(2026, 12, 11);
        snapshot.config = new Config(1, reference, reference.minusYears(1), reference,
                BigDecimal.valueOf(20), 15, 30, 60, 30, true, 7, null, null);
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

    @ParameterizedTest
    @ValueSource(strings = {"EMPLOYEE", "MANAGER", "TRAINING"})
    void showsOnlyKnownPositivePricesAndCountsAllMatches(String role) {
        addCourse("free", "Excel Basics", "Office", "0", true);
        var first = addCourse("paid-1", "Excel Advanced", "Office", "42.50", true);
        addCourse("paid-2", "Excel Reporting", "Office", "75", true);
        addCourse("unknown", "Excel Tips", "Office", null, true);
        addCourse("inactive", "Excel Legacy", "Office", "71", false);

        var result = gateway.call(caller(role), PAID_TOOL, Map.of("limit", 1));

        assertEquals(Map.of("total", 2, "items", List.of(Views.course(first))), result.data());
        assertEquals(List.of("course:paid-1"), result.evidenceIds());
        assertTrue(result.summary().contains("Found 2 active paid courses. Showing the first 1."));
        assertTrue(result.summary().contains("\"Excel Advanced\" (EUR 42.5)"));
    }

    @Test
    void supportsTopicSearchAndKeepsUnfilteredCatalogueAvailable() {
        var excel = addCourse("excel", "Excel Advanced", "Office", "42", true);
        addCourse("safety", "Fire Safety", "Safety", "75", true);
        addCourse("free", "Excel Introduction", "Office", "0", true);
        var caller = caller("TRAINING");

        var matching = gateway.call(caller, PAID_TOOL, Map.of("query", "  OFFICE "));
        assertEquals(Map.of("total", 1, "items", List.of(Views.course(excel))), matching.data());
        var missing = gateway.call(caller, PAID_TOOL, Map.of("query", "mathematics"));
        assertEquals(Map.of("total", 0, "items", List.of()), missing.data());
        assertEquals("No active paid courses found.", missing.summary());
        assertEquals(List.of("course:excel", "course:free"),
                gateway.call(caller, "search_training_catalogue", Map.of("query", "excel")).evidenceIds());
    }

    @Test
    void searchesTitleWordsAndCountsActiveMatchesBeforeLimitingTheResults() {
        addCourse("docker-intro", "Docker: Foundations", "Tools", "0", true);
        addCourse("docker-build", "Docker: Build and Optimize Images", "Tools", "10", true);
        addCourse("docker-old", "Docker Legacy", "Tools", "0", false);
        var exact = addCourse("m365", "Data classification Microsoft 365", "Tools", "0", true);
        addCourse("m365-part2", "Data classification Microsoft 365: Part 2", "Tools", "0", true);
        var employee = caller("EMPLOYEE");

        var docker = gateway.call(employee, "search_training_catalogue", Map.of("query", "Docker", "limit", 1));
        assertEquals(2, docker.total());
        assertEquals(1, docker.evidenceIds().size());

        var title = gateway.call(employee, "search_training_catalogue",
                Map.of("query", "DATA CLASSIFICATION, Microsoft 365"));
        assertEquals(List.of(Views.course(exact)), title.data());

        var narrowed = gateway.call(employee, "search_training_catalogue",
                Map.of("query", "docker beginner", "price", "free"));
        assertEquals(1, narrowed.total());
        assertEquals(List.of("course:docker-intro"), narrowed.evidenceIds());
    }

    private Course addCourse(String id, String title, String category, String price, boolean active) {
        var course = new Course(id, "Test", null, title, category, BigDecimal.valueOf(2),
                price == null ? null : new BigDecimal(price), active, null, 1);
        snapshot.courses.put(id, course);
        return course;
    }

    private static Caller caller(String role) {
        UUID user = UUID.randomUUID();
        return new Caller(user, user, UUID.randomUUID(), role);
    }
}
