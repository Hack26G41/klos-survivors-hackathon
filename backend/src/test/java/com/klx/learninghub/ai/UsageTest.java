package com.klx.learninghub.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.klx.learninghub.common.Props;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

/** Tokens are only ever what the provider reported; cost only exists when prices are configured. */
class UsageTest {
    private static ChatResponse reply(String text, int in, int out) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))), ChatResponseMetadata.builder().usage(new DefaultUsage(in, out)).build());
    }

    private static ChatService service(ChatModel model, int timeoutSeconds) {
        @SuppressWarnings("unchecked") ObjectProvider<ChatModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        Props props = new Props(); props.aiEnabled = true; props.aiTimeout = timeoutSeconds;
        ChatService chat = new ChatService(null, null, provider, props, null);
        ReflectionTestUtils.setField(chat, "openAiKey", "test-key");
        return chat;
    }

    private static ChatModel modelAnswering(ChatResponse response) {
        ChatModel model = mock(ChatModel.class);
        when(model.getDefaultOptions()).thenReturn(ChatOptions.builder().build());
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenReturn(response);
        return model;
    }

    @Test
    void usageIsCountedEvenWhenTheAnswerIsRejected() {
        var p = service(modelAnswering(reply("You have 999 obligations.", 120, 30)), 5).phrase("how many?", "{\"n\":3}", "You have 3 obligations.");
        assertThat(p.text()).isNull();
        assertThat(p.inputTokens()).isEqualTo(120);
        assertThat(p.outputTokens()).isEqualTo(30);
        assertThat(p.unknown()).isFalse();
    }

    @Test
    void aTimeoutLeavesTheUsageUnknown() {
        ChatModel slow = modelAnswering(null);
        when(slow.call(any(Prompt.class))).thenAnswer(i -> { Thread.sleep(3000); return reply("late", 1, 1); });
        var p = service(slow, 1).phrase("q", "{}", "d");
        assertThat(p.text()).isNull();
        assertThat(p.unknown()).isTrue();
    }

    @Test
    void noModelMeansNoTokens() {
        var p = service(null, 1).phrase("q", "{}", "d");
        assertThat(p).isEqualTo(ChatService.Phrasing.NOT_CALLED);
    }

    @Test
    void addsUpToolTimeAndPricesTheTokens() {
        Usage u = Usage.of(List.of(Map.of("durationMs", 40L), Map.of("durationMs", 2L)), new ChatService.Phrasing("x", 1_000_000, 500_000, false));
        assertThat(u.toolCalls()).isEqualTo(2);
        assertThat(u.toolMs()).isEqualTo(42);
        assertThat(u.cost(new BigDecimal("2"), new BigDecimal("8"), new BigDecimal("0.9"))).isEqualByComparingTo("5.4");
        assertThat(u.cost(new BigDecimal("2"), null, BigDecimal.ONE)).isNull();
        assertThat(Props.amount("")).isNull();
        assertThat(Props.amount("abc")).isNull();
        assertThat(Props.amount(" 0.25 ")).isEqualByComparingTo("0.25");
    }
}
