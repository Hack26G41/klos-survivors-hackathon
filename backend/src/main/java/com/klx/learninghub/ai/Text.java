package com.klx.learninghub.ai;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Human-readable wording shared by every assistant answer. Labels match the UI ("non-compliant", "at risk"). */
public final class Text {
    private Text() {}

    public static String label(String status) {
        if (status == null) return "unknown";
        return switch (status) {
            case "NON_COMPLIANT" -> "non-compliant";
            case "AT_RISK" -> "at risk";
            case "COMPLIANT" -> "compliant";
            case "UNRESOLVED" -> "unresolved";
            case "NOT_APPLICABLE" -> "not applicable";
            case "NOT_COMPLETED" -> "not completed";
            case "NOT_STARTED" -> "not started";
            case "IN_PROGRESS" -> "in progress";
            default -> status.replace('_', ' ').toLowerCase(Locale.ROOT);
        };
    }

    /** "53 non-compliant, 1 at risk and 1 compliant" from a status->count map, largest first, zero counts omitted. */
    public static String counts(Map<String, ? extends Number> counts) {
        List<String> parts = counts.entrySet().stream().filter(e -> e.getValue().longValue() > 0)
                .sorted((a, b) -> Long.compare(b.getValue().longValue(), a.getValue().longValue()))
                .map(e -> e.getValue().longValue() + " " + label(e.getKey())).toList();
        return join(parts);
    }

    public static String join(List<String> parts) {
        if (parts.isEmpty()) return "none";
        if (parts.size() == 1) return parts.get(0);
        return String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.get(parts.size() - 1);
    }

    public static String plural(long n, String one, String many) { return n + " " + (n == 1 ? one : many); }

    /** "and 3 more" suffix when a list was truncated, otherwise an empty string. */
    public static String more(long total, long shown) { return total > shown ? " and " + (total - shown) + " more" : ""; }

    public static String label(String status, String lang) { return Msg.f(lang, label(status)); }

    /** {@link #counts(Map)} in the question's language. */
    public static String counts(Map<String, ? extends Number> counts, String lang) {
        return join(counts.entrySet().stream().filter(e -> e.getValue().longValue() > 0)
                .sorted((a, b) -> Long.compare(b.getValue().longValue(), a.getValue().longValue()))
                .map(e -> e.getValue().longValue() + " " + label(e.getKey(), lang)).toList(), lang);
    }

    public static String join(List<String> parts, String lang) {
        if (parts.isEmpty()) return Msg.f(lang, "none");
        if (parts.size() == 1) return parts.get(0);
        return String.join(", ", parts.subList(0, parts.size() - 1)) + " " + Msg.f(lang, "and") + " " + parts.get(parts.size() - 1);
    }

    public static String more(long total, long shown, String lang) { return total > shown ? " " + Msg.f(lang, "and {0} more", total - shown) : ""; }
}
