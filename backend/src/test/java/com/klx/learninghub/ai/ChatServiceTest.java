package com.klx.learninghub.ai;

import com.klx.learninghub.common.ApiException;
import com.klx.learninghub.common.Json;
import com.klx.learninghub.common.Props;
import com.klx.learninghub.security.Caller;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ChatServiceTest {
    @ParameterizedTest
    @CsvSource({"EMPLOYEE, hello", "MANAGER, Hi!", "TRAINING, Good morning"})
    void completesGreetingWithoutReadingLearningDataOrCallingAModel(String role, String greeting) {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ChatService chat = new ChatService(jdbc, noLearningReads(), modelEnabled(), null);
        UUID execution = UUID.randomUUID();

        chat.run(caller(role), execution, greeting);

        assertEquals(4, jdbc.completion.size());
        assertTrue(((String) jdbc.completion.get(0)).startsWith("Hello!"));
        assertEquals("COMPLETE", jdbc.completion.get(2));
        assertEquals(execution, jdbc.completion.get(3));
        Map<?, ?> metadata = Json.read((String) jdbc.completion.get(1), Map.class);
        assertEquals("DETERMINISTIC", metadata.get("mode"));
        assertEquals(List.of(), metadata.get("steps"));
        assertEquals(List.of(), metadata.get("evidence"));
        assertFalse(metadata.containsKey("period"));
        assertFalse(metadata.containsKey("referenceDate"));
    }

    @Test
    void answersAtRiskCertificateQuestionFromTheSignedInEmployeesRecords() {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        Caller employee = caller("EMPLOYEE");
        String summary = "Your at-risk certificate is First Aid, which expires on 2026-12-15.";
        ToolGateway tools = new ToolGateway(null, null, null, null, null, null, null) {
            @Override
            public ToolResult call(Caller caller, String name, Map<String, Object> args) {
                assertSame(employee, caller);
                assertEquals("get_my_certifications", name);
                assertEquals(Map.of("query", "at_risk", "limit", 5), args);
                return new ToolResult(LocalDate.of(2026, 12, 10), "AVAILABLE",
                        List.of("certification:own"), List.of(), summary);
            }
        };
        ChatService chat = new ChatService(jdbc, tools, modelEnabled(), null);

        chat.run(employee, UUID.randomUUID(), "What certificate is at risk?");

        Map<?, ?> metadata = jdbc.completedMetadata();
        assertEquals(summary, jdbc.completion.get(0));
        assertEquals("DETERMINISTIC", metadata.get("mode"));
        assertEquals(List.of(Map.of("tool", "get_my_certifications", "availability", "AVAILABLE")),
                metadata.get("steps"));
        assertEquals(List.of("certification:own"), metadata.get("evidence"));
    }

    @ParameterizedTest
    @CsvSource({
            "do i have any training at risk, false",
            "Which of my training obligations are at risk?, false",
            "Which training courses or certificates are at risk?, true",
            "Which of my obligations are at risk?, true"
    })
    void answersAtRiskTrainingInTheRequestedCategories(String question, boolean includeCertificates) {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        Caller employee = caller("EMPLOYEE");
        List<String> calledTools = new ArrayList<>();
        String trainingSummary = "You have 1 mandatory training course at risk: Budgets (due 2026-12-15).";
        String certificateSummary = "You have no certifications at risk.";
        ToolGateway tools = new ToolGateway(null, null, null, null, null, null, null) {
            @Override
            public ToolResult call(Caller caller, String name, Map<String, Object> args) {
                assertSame(employee, caller);
                assertEquals(Map.of("query", "at_risk", "limit", 5), args);
                calledTools.add(name);
                return switch (name) {
                    case "get_my_pending_training" -> new ToolResult(LocalDate.of(2026, 12, 10), "AVAILABLE",
                            List.of("obligation:own"), List.of(), trainingSummary);
                    case "get_my_certifications" -> new ToolResult(LocalDate.of(2026, 12, 10), "AVAILABLE",
                            List.of(), List.of(), certificateSummary);
                    default -> fail("Unexpected learning tool call: " + name);
                };
            }
        };
        ChatService chat = new ChatService(jdbc, tools, modelEnabled(), null);

        chat.run(employee, UUID.randomUUID(), question);

        assertEquals(includeCertificates ? List.of("get_my_pending_training", "get_my_certifications") : List.of("get_my_pending_training"),
                calledTools);
        assertEquals(includeCertificates ? trainingSummary + " " + certificateSummary : trainingSummary, jdbc.completion.get(0));
        Map<?, ?> metadata = jdbc.completedMetadata();
        assertEquals("DETERMINISTIC", metadata.get("mode"));
        assertEquals(List.of("obligation:own"), metadata.get("evidence"));
    }

    @ParameterizedTest
    @CsvSource({
            "EMPLOYEE, which catalogue is not free?,",
            "EMPLOYEE, whcih catalogue is paid,",
            "MANAGER, Which courses are not free?,",
            "TRAINING, List paid courses about Excel., Excel"
    })
    void answersPaidCatalogueQuestionsWithTheToolPriceSummary(String role, String question, String query) {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        Caller signedIn = caller(role);
        String priceSummary = "There is 1 paid course: Excel Basics (25 EUR).";
        ToolGateway tools = new ToolGateway(null, null, null, null, null, null, null) {
            @Override
            public ToolResult call(Caller caller, String name, Map<String, Object> args) {
                assertSame(signedIn, caller);
                assertEquals("search_paid_training_catalogue", name);
                assertEquals(query == null ? Map.of("limit", 5) : Map.of("query", query, "limit", 5), args);
                return new ToolResult(LocalDate.of(2026, 12, 10), "AVAILABLE",
                        List.of("course:excel"), List.of(), priceSummary);
            }
        };
        ChatService chat = new ChatService(jdbc, tools, modelEnabled(), null);

        chat.run(signedIn, UUID.randomUUID(), question);

        assertEquals(priceSummary, jdbc.completion.get(0));
        Map<?, ?> metadata = jdbc.completedMetadata();
        assertEquals("DETERMINISTIC", metadata.get("mode"));
        assertEquals(List.of(Map.of("tool", "search_paid_training_catalogue", "availability", "AVAILABLE")),
                metadata.get("steps"));
        assertEquals(List.of("course:excel"), metadata.get("evidence"));
    }

    @Test
    void keepsPaidTrainingRequestQuestionsOnTheRequestWorkflow() {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        List<String> calledTools = new ArrayList<>();
        ToolGateway tools = new ToolGateway(null, null, null, null, null, null, null) {
            @Override
            public ToolResult call(Caller caller, String name, Map<String, Object> args) {
                calledTools.add(name);
                return new ToolResult(LocalDate.of(2026, 12, 10), "AVAILABLE", List.of(), List.of(), "Result.");
            }
        };
        ChatService chat = new ChatService(jdbc, tools, new Props(), null);

        chat.run(caller("MANAGER"), UUID.randomUUID(), "How many training requests were for paid courses?");

        jdbc.completedMetadata();
        assertTrue(calledTools.contains("get_training_kpis"));
        assertFalse(calledTools.contains("search_paid_training_catalogue"));
    }

    @ParameterizedTest
    @CsvSource({
            "'I want to improve project management skills, do u have any suggestion?', project management, false",
            "I want to request training on project management, project management, true",
            "Create a request for this course Data classification Microsoft 365, Data classification Microsoft 365, true",
            "Please request Data classification Microsoft 365, Data classification Microsoft 365, true",
            "I want to take Data classification Microsoft 365, Data classification Microsoft 365, true",
            "Do you have any Docker trainings?, Docker, false",
            "I want a training in Docker, Docker, false",
            "'i wanna do a training in docker, what do you suggest?', docker, false",
            "I'm looking for Docker training. Any recommendations?, Docker, false",
            "What Docker training do you recommend?, Docker, false",
            "I'd like to take a Docker course. Could you suggest a few?, Docker, true",
            "'Create a request for this course Planning, Budgeting and Forecasting', 'Planning, Budgeting and Forecasting', true"
    })
    void retrievesCatalogueMatchesAndPreparesTrainingRequests(String prompt, String query, boolean request) {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        Caller employee = caller("EMPLOYEE");
        var course = Map.of("id", "C00175", "title", "Project Management Basics");
        ToolGateway tools = new ToolGateway(null, null, null, null, null, null, null) {
            @Override
            public ToolResult call(Caller caller, String name, Map<String, Object> args) {
                assertSame(employee, caller);
                assertEquals("search_training_catalogue", name);
                assertEquals(Map.of("query", query, "limit", 5), args);
                return new ToolResult(LocalDate.of(2026, 12, 10), "AVAILABLE",
                        List.of("course:C00175"), List.of(course), "I found one matching course.");
            }
        };
        ChatService chat = new ChatService(jdbc, tools, modelEnabled(), null);

        chat.run(employee, UUID.randomUUID(), prompt);

        Map<?, ?> metadata = jdbc.completedMetadata();
        assertEquals(List.of(course), metadata.get("courses"));
        assertEquals(List.of("course:C00175"), metadata.get("evidence"));
        if (request) assertEquals("REQUEST_TRAINING", ((Map<?, ?>) metadata.get("action")).get("kind"));
        else assertFalse(metadata.containsKey("action"));
    }

    @ParameterizedTest
    @CsvSource({
            "create a request for this course Data classification Microsoft 365 (C00001), true",
            "Could you create a request for c00001?, true",
            "Request training C00001, true",
            "Request C00001, true",
            "Create a training request for C00001, false"
    })
    void looksUpTheExactActiveCourseBeforeOfferingRequestReview(String prompt, boolean available) {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        Caller employee = caller("EMPLOYEE");
        var course = Map.of("id", "C00001", "title", "Data classification Microsoft 365");
        ToolGateway tools = new ToolGateway(null, null, null, null, null, null, null) {
            @Override
            public ToolResult call(Caller caller, String name, Map<String, Object> args) {
                assertSame(employee, caller);
                assertEquals("get_course_details", name);
                assertEquals(Map.of("courseId", "C00001", "limit", 5), args);
                if (!available) throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_VISIBLE", "Course not visible");
                return new ToolResult(LocalDate.of(2026, 12, 10), "AVAILABLE",
                        List.of("course:C00001"), course, "Course C00001: Data classification Microsoft 365.");
            }
        };
        ChatService chat = new ChatService(jdbc, tools, modelEnabled(), null);

        chat.run(employee, UUID.randomUUID(), prompt);

        Map<?, ?> metadata = jdbc.completedMetadata();
        if (available) {
            assertEquals(List.of(course), metadata.get("courses"));
            assertEquals(List.of("course:C00001"), metadata.get("evidence"));
            assertEquals("REQUEST_TRAINING", ((Map<?, ?>) metadata.get("action")).get("kind"));
        } else {
            assertFalse(metadata.containsKey("action"));
            assertFalse(metadata.containsKey("courses"));
            assertEquals("I couldn’t find an active course with ID C00001.", jdbc.completion.get(0));
        }
    }

    @Test
    void rejectsTrainingRequestCommandsFromNonEmployeeRoles() {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ChatService chat = new ChatService(jdbc, noLearningReads(), modelEnabled(), null);

        chat.run(caller("TRAINING"), UUID.randomUUID(), "Create a request for this course Data classification Microsoft 365 (C00001)");

        assertFalse(jdbc.completedMetadata().containsKey("action"));
        assertTrue(((String) jdbc.completion.get(0)).contains("signed-in role"));
    }

    @Test
    void narrowsTheSavedSearchAndResolvesTheDisplayedChoice() {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        Caller employee = caller("EMPLOYEE");
        UUID execution = UUID.randomUUID();
        jdbc.previousCatalogue = Json.write(Map.of("search", Map.of("terms", "docker"), "options", List.of("C00001", "C00002")));
        var course = Map.of("id", "C00002", "title", "Docker Foundations");
        ToolGateway tools = new ToolGateway(null, null, null, null, null, null, null) {
            @Override
            public ToolResult call(Caller caller, String name, Map<String, Object> args) {
                assertSame(employee, caller);
                if ("search_training_catalogue".equals(name)) {
                    assertEquals(Map.of("limit", 5, "query", "docker beginner", "price", "free"), args);
                    return new ToolResult(LocalDate.of(2026, 12, 10), "AVAILABLE", List.of("course:C00002"),
                            List.of(course), "I found one matching course.", 1);
                }
                assertEquals("get_course_details", name);
                assertEquals(Map.of("limit", 5, "courseId", "C00002"), args);
                return new ToolResult(LocalDate.of(2026, 12, 10), "AVAILABLE", List.of("course:C00002"),
                        course, "Course C00002: Docker Foundations.");
            }
        };
        ChatService chat = new ChatService(jdbc, tools, modelEnabled(), null);

        chat.run(employee, execution, "I prefer a free beginner course");

        assertEquals(List.of(execution, employee.userId(), employee.employeeId(), "EMPLOYEE"), jdbc.contextArgs);
        Map<?, ?> metadata = jdbc.completedMetadata();
        assertEquals(1, metadata.get("catalogueTotal"));
        assertEquals(List.of(course), metadata.get("courses"));
        jdbc.previousCatalogue = Json.write(metadata.get("catalogueContext"));
        jdbc.completion = List.of();

        chat.run(employee, UUID.randomUUID(), "Request that one");

        metadata = jdbc.completedMetadata();
        assertEquals(List.of(course), metadata.get("courses"));
        assertEquals("REQUEST_TRAINING", ((Map<?, ?>) metadata.get("action")).get("kind"));
    }

    @ParameterizedTest
    @CsvSource({
            "MANAGER, Please approve request R012, APPROVE_REQUEST",
            "TRAINING, Decline training request r012, DECLINE_REQUEST",
            "EMPLOYEE, Approve request R012,"
    })
    void preparesDecisionsOnlyForApproverRoles(String role, String prompt, String kind) {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ChatService chat = new ChatService(jdbc, noLearningReads(), modelEnabled(), null);

        chat.run(caller(role), UUID.randomUUID(), prompt);

        Map<?, ?> metadata = jdbc.completedMetadata();
        if (kind == null) assertFalse(metadata.containsKey("action"));
        else assertEquals(Map.of("kind", kind, "requestId", "R012"), metadata.get("action"));
    }

    @ParameterizedTest
    @CsvSource({
            "Which of Alice’s certifications are at risk?",
            "What certificates does alice@example.invalid have?",
            "Which of Alice’s courses are at risk?",
            "Which certificates belong to Jane Example?"
    })
    void declinesQuestionsAboutSomeoneElsesRecordsBeforeCallingAToolOrModel(String question) {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ChatService chat = new ChatService(jdbc, noLearningReads(), modelEnabled(), null);

        chat.run(caller("EMPLOYEE"), UUID.randomUUID(), question);

        Map<?, ?> metadata = jdbc.completedMetadata();
        assertTrue(((String) jdbc.completion.get(0)).contains("signed-in role"));
        assertEquals(List.of(), metadata.get("steps"));
        assertEquals(List.of(), metadata.get("evidence"));
    }

    @ParameterizedTest
    @CsvSource({"What is the capital of France?", "Can you give me a pancake recipe?", "What should I cook next?"})
    void declinesQuestionsOutsideLearningHubWhenTheModelIsUnavailable(String question) {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ChatService chat = new ChatService(jdbc, noLearningReads(), modelEnabled(), null);

        chat.run(caller("EMPLOYEE"), UUID.randomUUID(), question);

        Map<?, ?> metadata = jdbc.completedMetadata();
        assertTrue(((String) jdbc.completion.get(0)).contains("I can’t answer that"));
        assertEquals(List.of(), metadata.get("steps"));
        assertEquals(List.of(), metadata.get("evidence"));
    }

    @ParameterizedTest
    @CsvSource({
            "EMPLOYEE, 'Hi, what is my next deadline?', get_my_next_deadline",
            "MANAGER, Who in my team is non-compliant?, get_team_non_compliant_employees",
            "TRAINING, What is the overall compliance rate?, get_company_compliance"
    })
    void routesLearningQuestionsToTheRoleScopedTools(String role, String question, String expectedTool) {
        ChatService chat = new ChatService(null, null, null, null);

        var toolNames = chat.plan(caller(role), question).stream().map(step -> step[0]).toList();

        assertTrue(toolNames.contains(expectedTool));
    }

    private static Caller caller(String role) {
        return new Caller(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), role);
    }

    private static ToolGateway noLearningReads() {
        return new ToolGateway(null, null, null, null, null, null, null) {
            @Override
            public ToolResult call(Caller caller, String name, Map<String, Object> args) {
                return fail("Unexpected learning tool call: " + name);
            }
        };
    }

    private static Props modelEnabled() {
        Props props = new Props();
        props.aiEnabled = true;
        return props;
    }

    private static class RecordingJdbcTemplate extends JdbcTemplate {
        private List<Object> completion = List.of();
        private List<Object> contextArgs = List.of();
        private String previousCatalogue;

        Map<?, ?> completedMetadata() {
            assertEquals(4, completion.size());
            assertEquals("COMPLETE", completion.get(2));
            return Json.read((String) completion.get(1), Map.class);
        }

        @Override
        public <T> List<T> queryForList(String sql, Class<T> elementType, Object... args) {
            assertTrue(sql.contains("previous.seq = current.seq - 2"));
            contextArgs = List.of(args);
            return previousCatalogue == null ? List.of() : List.of(elementType.cast(previousCatalogue));
        }

        @Override
        public int update(String sql, Object... args) {
            assertTrue(sql.startsWith("update chat_message set content"), sql);
            assertTrue(completion.isEmpty(), "Expected a single completion write");
            completion = List.of(args);
            return 1;
        }
    }
}
