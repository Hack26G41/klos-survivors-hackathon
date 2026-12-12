package com.klx.learninghub.ai;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What one answer really used. Tokens come only from the model provider's response metadata, never from text length:
 * an answer the model did not write costs 0, and a call whose usage was not reported marks the total as partial.
 */
record Usage(int toolCalls, long toolMs, long inputTokens, long outputTokens, boolean partial) {

    static Usage of(List<Map<String, Object>> steps, ChatService.Phrasing model) {
        long ms = 0;
        for (var s : steps) if (s.get("durationMs") instanceof Number n) ms += n.longValue();
        return new Usage(steps.size(), ms, model.inputTokens(), model.outputTokens(), model.unknown());
    }

    /** Stored in the message metadata. {@code costEur} is null unless both prices and the rate to EUR are configured. */
    Map<String, Object> toMap(BigDecimal inputPerMillion, BigDecimal outputPerMillion, BigDecimal eurRate) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("toolCalls", toolCalls); m.put("toolMs", toolMs); m.put("inputTokens", inputTokens); m.put("outputTokens", outputTokens);
        m.put("costEur", cost(inputPerMillion, outputPerMillion, eurRate));
        m.put("partial", partial);
        return m;
    }

    BigDecimal cost(BigDecimal inputPerMillion, BigDecimal outputPerMillion, BigDecimal eurRate) {
        if (inputPerMillion == null || outputPerMillion == null || eurRate == null) return null;
        return inputPerMillion.multiply(BigDecimal.valueOf(inputTokens)).add(outputPerMillion.multiply(BigDecimal.valueOf(outputTokens)))
                .multiply(eurRate).divide(BigDecimal.valueOf(1_000_000), 8, RoundingMode.HALF_UP).stripTrailingZeros();
    }
}
