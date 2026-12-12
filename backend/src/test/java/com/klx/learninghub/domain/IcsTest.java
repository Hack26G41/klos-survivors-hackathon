package com.klx.learninghub.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IcsTest {
    @Test void escapesSpecialCharacters() {
        assertEquals("a\\, b\\; c\\\\d\\ne", Ics.escape("a, b; c\\d\ne"));
    }

    @Test void buildsAllDayEventsWithCrlf() {
        String out = Ics.calendar("Cal", LocalDate.of(2026, 12, 10), List.of(new Ics.Event("u1", LocalDate.of(2026, 12, 31), "Deadline: Safety", "Status: AT_RISK")));
        assertTrue(out.startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"));
        assertTrue(out.contains("DTSTART;VALUE=DATE:20261231\r\n"));
        assertTrue(out.contains("DTEND;VALUE=DATE:20270101\r\n"));
        assertTrue(out.contains("UID:u1@klx-learning-hub\r\n"));
        assertTrue(out.endsWith("END:VCALENDAR\r\n"));
        assertFalse(out.replace("\r\n", "").contains("\n"));
    }

    @Test void foldsLongLinesAtSeventyFiveOctets() {
        String title = "É".repeat(80);
        String out = Ics.calendar("Cal", LocalDate.of(2026, 1, 1), List.of(new Ics.Event("u", LocalDate.of(2026, 1, 2), title, null)));
        for (String line : out.split("\r\n")) assertTrue(line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 75, "line too long: " + line.length());
        assertEquals(title, String.join("", java.util.Arrays.stream(out.split("\r\n")).dropWhile(l -> !l.startsWith("SUMMARY:")).takeWhile(l -> l.startsWith("SUMMARY:") || l.startsWith(" "))
                .map(l -> l.startsWith("SUMMARY:") ? l.substring(8) : l.substring(1)).toList()));
    }
}
