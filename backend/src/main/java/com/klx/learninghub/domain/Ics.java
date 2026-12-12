package com.klx.learninghub.domain;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Minimal RFC 5545 writer: all-day events, escaped text, 75-octet line folding, CRLF. DTSTAMP is the reference date so the feed is stable. */
public final class Ics {
    private Ics() {}
    public record Event(String uid, LocalDate date, String summary, String description) {}
    private static final DateTimeFormatter D = DateTimeFormatter.BASIC_ISO_DATE;

    public static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "");
    }

    static void line(StringBuilder sb, String l) {
        byte[] b = l.getBytes(StandardCharsets.UTF_8);
        if (b.length <= 75) { sb.append(l).append("\r\n"); return; }
        StringBuilder cur = new StringBuilder(); int bytes = 0; boolean first = true;
        for (int i = 0; i < l.length(); ) {
            int cp = l.codePointAt(i); String ch = new String(Character.toChars(cp)); int n = ch.getBytes(StandardCharsets.UTF_8).length;
            int limit = first ? 75 : 74;
            if (bytes + n > limit) { sb.append(first ? "" : " ").append(cur).append("\r\n"); cur.setLength(0); bytes = 0; first = false; }
            cur.append(ch); bytes += n; i += Character.charCount(cp);
        }
        if (cur.length() > 0) sb.append(first ? "" : " ").append(cur).append("\r\n");
    }

    public static String calendar(String name, LocalDate stamp, List<Event> events) {
        StringBuilder sb = new StringBuilder();
        line(sb, "BEGIN:VCALENDAR"); line(sb, "VERSION:2.0"); line(sb, "PRODID:-//KLx//Learning Hub//EN"); line(sb, "CALSCALE:GREGORIAN");
        line(sb, "X-WR-CALNAME:" + escape(name));
        for (Event e : events) {
            line(sb, "BEGIN:VEVENT");
            line(sb, "UID:" + e.uid() + "@klx-learning-hub");
            line(sb, "DTSTAMP:" + stamp.format(D) + "T000000Z");
            line(sb, "DTSTART;VALUE=DATE:" + e.date().format(D));
            line(sb, "DTEND;VALUE=DATE:" + e.date().plusDays(1).format(D));
            line(sb, "SUMMARY:" + escape(e.summary()));
            if (e.description() != null && !e.description().isBlank()) line(sb, "DESCRIPTION:" + escape(e.description()));
            line(sb, "TRANSP:TRANSPARENT");
            line(sb, "END:VEVENT");
        }
        line(sb, "END:VCALENDAR");
        return sb.toString();
    }
}
