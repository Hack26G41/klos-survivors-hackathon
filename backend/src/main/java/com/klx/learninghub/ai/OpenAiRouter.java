package com.klx.learninghub.ai;

import com.klx.learninghub.common.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

final class OpenAiRouter {
    private static final Logger log = LoggerFactory.getLogger(OpenAiRouter.class);
    private static final URI RESPONSES = URI.create("https://api.openai.com/v1/responses");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private static final AtomicBoolean CONNECTED = new AtomicBoolean();
    private static final Pattern PUBLIC_TEXT = Pattern.compile("[a-z\\s,.?!-]{1,240}");
    private static final Set<String> ROUTING_WORDS = Set.of(("""
            a about access active all am an and any are as assigned assignments at approved approvals average be been
            below between business by can catalogue catalog certifications certification certificate certificates company
            complete completed compliance compliant configuration could course courses current dashboard date deadline
            deadlines decisions direct do does due employee employees expiring expired find finance first for free from
            get has have help how hub i in is it kpi kpis latest learning list long mandatory many manager me member
            members metrics missing month my near need next non not of on open or our overall overdue paid path paths
            pending please rate ready recommendations recommended recorded remaining report reports request requests required risk
            scoped see show since soon stage status still team tell the their them this time to total training trainings
            unit units upcoming was week what when where which who with would year
            """).strip().split("\\s+"));
    private static final Map<String, Object> CATALOGUE_REPLY = Map.of(
            "type", "object", "additionalProperties", false,
            "required", java.util.List.of("message"),
            "properties", Map.of("message", Map.of("type", "string")));
    private static final String CATALOGUE_INSTRUCTIONS = """
            Write one brief, natural closing sentence for a Learning Hub course search. The app already states the
            exact count and displays verified course cards. Use the supplied search outcome only to decide what
            to say next. If there are multiple matches, ask which option fits or invite narrowing by title words,
            price, or duration. If there is a single match and requests are available, say the Request course
            button submits it for approval. If there are no matches, ask for a different title or broader criteria. Keep the line
            specific to selecting catalogue courses. Do not include numbers, individual course names, prices,
            durations, personal details, or claim any request was submitted. Return only the message in the schema.
            """;

    private OpenAiRouter() {}

    /** Cloud routing accepts only generic vocabulary. Questions containing names, IDs, or arbitrary text stay local. */
    static String publicQuestion(String question) {
        String normalized = question.strip().toLowerCase(Locale.ROOT);
        if (!PUBLIC_TEXT.matcher(normalized).matches()) return null;
        for (String word : normalized.split("[\\s,.?!-]+")) {
            if (!word.isEmpty() && !ROUTING_WORDS.contains(word)) return null;
        }
        return normalized;
    }

    static String route(String apiKey, String model, String instructions, String question, Map<String, Object> schema,
                        int timeoutSeconds) {
        try {
            HttpRequest request = HttpRequest.newBuilder(RESPONSES)
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(Json.write(payload(model, instructions, question, schema))))
                    .build();
            var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("OpenAI routing returned HTTP {}", response.statusCode());
                return null;
            }
            String text = outputText(response.body());
            if (text != null && CONNECTED.compareAndSet(false, true)) {
                log.info("OpenAI Responses API routing is active");
            }
            return text;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            log.warn("OpenAI routing was unavailable ({})", e.getClass().getSimpleName());
        }
        return null;
    }

    static String catalogueReply(String apiKey, String model, String outcome, boolean requestReview, int timeoutSeconds) {
        // Only the result shape is shared. The user message, search terms and catalogue rows stay in the app.
        String input = Json.write(Map.of("outcome", outcome, "requestReviewAvailable", requestReview));
        String reply = route(apiKey, model, CATALOGUE_INSTRUCTIONS, input, CATALOGUE_REPLY, timeoutSeconds);
        if (reply == null) return null;
        try {
            String message = Json.MAPPER.readTree(reply).path("message").asString("").strip();
            return message.isEmpty() || message.length() > 200 || message.matches("(?s).*\\d.*") ? null : message;
        } catch (RuntimeException e) {
            return null;
        }
    }

    static Map<String, Object> payload(String model, String instructions, String question, Map<String, Object> schema) {
        return Map.of(
                "model", model,
                "instructions", instructions,
                "input", question,
                "store", false,
                "max_output_tokens", 512,
                "reasoning", Map.of("effort", "low"),
                "text", Map.of("format", Map.of(
                        "type", "json_schema", "name", "learning_hub_route", "strict", true, "schema", schema)));
    }

    static String outputText(String body) {
        var response = Json.MAPPER.readTree(body);
        if (!"completed".equals(response.path("status").asString())) return null;
        StringBuilder text = new StringBuilder();
        for (var item : response.path("output")) {
            if (!"message".equals(item.path("type").asString())) continue;
            for (var part : item.path("content")) {
                if ("output_text".equals(part.path("type").asString())) text.append(part.path("text").asString());
            }
        }
        return text.isEmpty() ? null : text.toString();
    }
}
