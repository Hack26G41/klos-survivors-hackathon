package com.klx.learninghub.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** French and Portuguese answers stay whole: every sentence passed to {@link Msg#f} has both translations. */
class PhrasesTest {
    private static final Pattern CALL = Pattern.compile("Msg\\.f\\(\\s*[\\w.]+(?:\\([\\w.]*\\))?\\s*,\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*[,)]");

    @Test
    void everyTemplateHasFrenchAndPortuguese() throws IOException {
        Set<String> used = new LinkedHashSet<>();
        try (var files = Files.walk(Path.of("src/main/java/com/klx/learninghub/ai"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                var m = CALL.matcher(Files.readString(f));
                while (m.find()) used.add(m.group(1).translateEscapes());
            }
        }
        assertThat(used).hasSizeGreaterThan(40);
        assertThat(used.stream().filter(s -> !Phrases.P.containsKey(s)).toList()).isEmpty();
    }

    @Test
    void placeholdersSurviveTranslation() {
        var slot = Pattern.compile("\\{\\d}");
        for (var e : Phrases.P.entrySet()) {
            List<String> expected = slot.matcher(e.getKey()).results().map(r -> r.group()).sorted().toList();
            for (String translated : e.getValue())
                assertThat(slot.matcher(translated).results().map(r -> r.group()).sorted().toList()).as(e.getKey()).isEqualTo(expected);
        }
    }

    @Test
    void statusWordsFollowTheQuestionLanguage() {
        assertThat(Text.label("NON_COMPLIANT", "fr")).isEqualTo("non conforme");
        assertThat(Text.label("NON_COMPLIANT", "pt")).isEqualTo("não conforme");
        assertThat(Text.label("NON_COMPLIANT", "en")).isEqualTo("non-compliant");
    }
}
