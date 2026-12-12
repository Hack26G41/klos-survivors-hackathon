package com.klx.learninghub.ai;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OpenAiRouterTest {
    @Test
    void allowsGenericQuestionsAndKeepsIdentifiersAndFreeTextLocal() {
        assertEquals("which mandatory trainings am i missing?",
                OpenAiRouter.publicQuestion("Which mandatory trainings am I missing?"));
        assertNull(OpenAiRouter.publicQuestion("Show the training record for alice@example.invalid"));
        assertNull(OpenAiRouter.publicQuestion("Show training for Alice Example"));
        assertNull(OpenAiRouter.publicQuestion("Find course C00175"));
        assertNull(OpenAiRouter.publicQuestion("Find a course on an internal project"));
    }

    @Test
    void sendsOnlyTheRoutingInputAndParsesCompletedResponses() {
        var schema = Map.<String, Object>of("type", "object");
        var payload = OpenAiRouter.payload("gpt-6.2-sol", "Tool routing",
                "what is my next deadline?", schema);
        assertEquals(false, payload.get("store"));
        assertEquals("what is my next deadline?", payload.get("input"));

        assertEquals("{\"kind\":\"LEARNING\"}", OpenAiRouter.outputText("""
                {"status":"completed","output":[
                    {"type":"reasoning"},
                    {"type":"message","content":[{"type":"output_text","text":"{\\"kind\\":\\"LEARNING\\"}"}]}
                ]}
                """));
        assertNull(OpenAiRouter.outputText("{\"status\":\"incomplete\"}"));
    }
}
