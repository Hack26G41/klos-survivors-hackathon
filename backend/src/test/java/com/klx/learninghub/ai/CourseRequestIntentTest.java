package com.klx.learninghub.ai;

import static org.junit.jupiter.api.Assertions.*;

import com.klx.learninghub.domain.Model.Course;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** "I want a docker training": route to the catalogue with the topic, and match courses by word. */
class CourseRequestIntentTest {
    private static String[] catalogueStep(String role, String q) {
        var r = Intent.classify(role, q);
        assertEquals(Intent.Kind.PLAN, r.kind(), q);
        return r.plan().stream().filter(p -> p[0].equals("search_training_catalogue")).findFirst().orElse(null);
    }

    @Test void trainingRequestsSearchTheCatalogueForTheTopic() {
        assertEquals("docker", catalogueStep("EMPLOYEE", "I want a docker training")[1]);
        assertEquals("docker", catalogueStep("EMPLOYEE", "I'd like a Docker course please")[1]);
        assertEquals("excel", catalogueStep("EMPLOYEE", "Looking for an Excel training")[1]);
        assertEquals("python", catalogueStep("EMPLOYEE", "Can I take a Python class?")[1]);
        assertEquals("kubernetes", catalogueStep("EMPLOYEE", "I want to learn Kubernetes")[1]);
        assertEquals("leadership", catalogueStep("EMPLOYEE", "Which courses can I take about leadership?")[1]);
        assertEquals("docker", catalogueStep("MANAGER", "Is there a docker training?")[1]);
    }

    @Test void questionsAboutOwnObligationsDoNotSearchTheCatalogue() {
        assertNull(catalogueStep("EMPLOYEE", "Are there trainings I am missing?"));
        assertNull(catalogueStep("EMPLOYEE", "I need to know my next training deadline"));
        assertNull(catalogueStep("EMPLOYEE", "Is my request still waiting for my manager?"));
    }

    @Test void topicDropsFillerWords() {
        assertEquals("docker", Intent.topic("I want a docker training"));
        assertEquals("c# programming", Intent.topic("Do you have a C# programming course?"));
        assertEquals("", Intent.topic("I want a training"));
    }

    private static Course course(String id, String title, String category) {
        return new Course(id, "LinkedIn", null, title, category, BigDecimal.ONE, BigDecimal.ZERO, true, null, 1, false);
    }

    @Test void searchMatchesWordStartsAndRanksTitleFirst() {
        var courses = List.of(
            course("C1", "Kubernetes Essentials", "Containers, Docker"),
            course("C2", "Learning Docker", "DevOps"),
            course("C3", "Solution: Dockerize your microservice", "DevOps"),
            course("C4", "Moby Dick and the Docks", "Literature"),
            course("C5", "Éthique professionnelle", "Compliance"));
        var ids = CatalogueSearch.rank(courses, "docker").stream().map(Course::courseId).toList();
        assertEquals(List.of("C2", "C3", "C1"), ids, "title matches first, category-only last, 'Docks' excluded");
        assertEquals(List.of("C5"), CatalogueSearch.rank(courses, "ethique").stream().map(Course::courseId).toList(), "accents are ignored");
    }

    @Test void searchPrefersCoursesMatchingEveryWordButFallsBackToSome() {
        var courses = List.of(course("C1", "Docker Deep Dive", "DevOps"), course("C2", "Docker for Developers", "DevOps"), course("C3", "Excel Basics", "Office"));
        assertEquals(List.of("C1"), CatalogueSearch.rank(courses, "docker deep").stream().map(Course::courseId).toList());
        assertEquals(List.of("C1", "C2"), CatalogueSearch.rank(courses, "docker kubernetes").stream().map(Course::courseId).toList());
        assertTrue(CatalogueSearch.rank(courses, "astrophysics").isEmpty());
    }
}
