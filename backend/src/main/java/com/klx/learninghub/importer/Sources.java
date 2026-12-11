package com.klx.learninghub.importer;

import org.apache.commons.csv.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** File readers and value parsers with strict, documented formats. */
public final class Sources {
    private Sources() {}

    public record Row(int number, Map<String, String> v) {
        public String get(String k) { String s = v.get(k); return s == null || s.isBlank() ? null : s.strip(); }
        public String raw() { return v.toString(); }
    }

    public static String sha256(Path p) throws IOException {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(p)) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) d.update(b, 0, n); }
            return HexFormat.of().formatHex(d.digest());
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public static List<String> headers = new ArrayList<>();

    /** Reads CSV; strips BOM, trims headers, row numbers are 1-based data rows. */
    public static List<Row> csv(Path p, char delim, List<String> headerOut) throws IOException {
        try (Reader r = new InputStreamReader(Files.newInputStream(p), StandardCharsets.UTF_8)) {
            CSVFormat f = CSVFormat.DEFAULT.builder().setDelimiter(delim).setHeader().setSkipHeaderRecord(true)
                    .setAllowMissingColumnNames(true).setIgnoreEmptyLines(true).setTrim(false).build();
            List<Row> out = new ArrayList<>();
            try (CSVParser parser = f.parse(r)) {
                List<String> hs = parser.getHeaderNames().stream().map(h -> h == null ? "" : h.replace("﻿", "").strip()).toList();
                if (headerOut != null) headerOut.addAll(hs);
                int n = 0;
                for (CSVRecord rec : parser) {
                    n++;
                    Map<String, String> m = new LinkedHashMap<>();
                    for (int i = 0; i < hs.size() && i < rec.size(); i++) m.put(hs.get(i), rec.get(i));
                    out.add(new Row(n, m));
                }
            }
            return out;
        }
    }

    /** Minimal streaming xlsx reader (handles t="s", "str", "inlineStr", "b", "d", "n"); avoids POI's ISO-date cell gap. */
    public static List<Row> xlsx(Path p, int sheet, int headerRow, List<String> headerOut) throws IOException {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(p.toFile())) {
            List<String> shared = new ArrayList<>();
            var sst = zip.getEntry("xl/sharedStrings.xml");
            if (sst != null) shared = sharedStrings(zip.getInputStream(sst));
            var entry = zip.getEntry("xl/worksheets/sheet" + (sheet + 1) + ".xml");
            if (entry == null) throw new IOException("Sheet not found");
            List<Map<Integer, String>> grid = new ArrayList<>();
            javax.xml.stream.XMLInputFactory f = javax.xml.stream.XMLInputFactory.newFactory();
            f.setProperty(javax.xml.stream.XMLInputFactory.SUPPORT_DTD, false);
            f.setProperty(javax.xml.stream.XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
            try (InputStream in = zip.getInputStream(entry)) {
                var r = f.createXMLStreamReader(in);
                Map<Integer, String> cur = null; int col = 0; String type = null; StringBuilder text = null; boolean inV = false;
                while (r.hasNext()) {
                    int ev = r.next();
                    if (ev == javax.xml.stream.XMLStreamConstants.START_ELEMENT) {
                        String n = r.getLocalName();
                        if (n.equals("row")) cur = new LinkedHashMap<>();
                        else if (n.equals("c")) { type = r.getAttributeValue(null, "t"); col = colIndex(r.getAttributeValue(null, "r")); text = new StringBuilder(); }
                        else if (n.equals("v") || n.equals("t")) inV = true;
                    } else if (ev == javax.xml.stream.XMLStreamConstants.CHARACTERS && inV && text != null) text.append(r.getText());
                    else if (ev == javax.xml.stream.XMLStreamConstants.END_ELEMENT) {
                        String n = r.getLocalName();
                        if (n.equals("v") || n.equals("t")) inV = false;
                        else if (n.equals("c") && cur != null && text != null) {
                            String v = text.toString();
                            if ("s".equals(type)) v = shared.get(Integer.parseInt(v.strip()));
                            else if ("b".equals(type)) v = v.strip().equals("1") ? "true" : "false";
                            if (v != null && (v.isBlank() || v.equals("None"))) v = null;
                            if (v != null) cur.put(col, v.strip());
                            text = null;
                        } else if (n.equals("row") && cur != null) { grid.add(cur); cur = null; }
                    }
                }
                r.close();
            } catch (javax.xml.stream.XMLStreamException e) { throw new IOException(e); }
            if (grid.size() <= headerRow) throw new IOException("Header row missing");
            Map<Integer, String> hr = grid.get(headerRow);
            int width = hr.keySet().stream().mapToInt(Integer::intValue).max().orElse(-1) + 1;
            List<String> hs = new ArrayList<>();
            for (int c = 0; c < width; c++) hs.add(hr.getOrDefault(c, ""));
            if (headerOut != null) headerOut.addAll(hs);
            List<Row> out = new ArrayList<>(); int n = 0;
            for (int i = headerRow + 1; i < grid.size(); i++) {
                Map<Integer, String> row = grid.get(i);
                if (row.isEmpty()) continue;
                Map<String, String> m = new LinkedHashMap<>();
                for (int c = 0; c < hs.size(); c++) m.put(hs.get(c), row.get(c));
                out.add(new Row(++n, m));
            }
            return out;
        }
    }

    private static int colIndex(String ref) {
        int c = 0;
        for (char ch : ref.toCharArray()) { if (!Character.isLetter(ch)) break; c = c * 26 + (Character.toUpperCase(ch) - 'A' + 1); }
        return c - 1;
    }

    private static List<String> sharedStrings(InputStream in) throws IOException {
        List<String> out = new ArrayList<>();
        try {
            javax.xml.stream.XMLInputFactory f = javax.xml.stream.XMLInputFactory.newFactory();
            f.setProperty(javax.xml.stream.XMLInputFactory.SUPPORT_DTD, false);
            var r = f.createXMLStreamReader(in);
            StringBuilder sb = null; boolean inT = false;
            while (r.hasNext()) {
                int ev = r.next();
                if (ev == javax.xml.stream.XMLStreamConstants.START_ELEMENT) { if (r.getLocalName().equals("si")) sb = new StringBuilder(); else if (r.getLocalName().equals("t")) inT = true; }
                else if (ev == javax.xml.stream.XMLStreamConstants.CHARACTERS && inT && sb != null) sb.append(r.getText());
                else if (ev == javax.xml.stream.XMLStreamConstants.END_ELEMENT) { if (r.getLocalName().equals("t")) inT = false; else if (r.getLocalName().equals("si")) { out.add(sb.toString()); sb = null; } }
            }
        } catch (javax.xml.stream.XMLStreamException e) { throw new IOException(e); }
        return out;
    }

    // ---- value parsers (all return null for blank; throw IllegalArgumentException for malformed) ----
    public static LocalDate iso(String s) {
        if (s == null || s.isBlank()) return null;
        s = s.strip();
        if (s.length() > 10) s = s.substring(0, 10);
        try { return LocalDate.parse(s); } catch (Exception e) { throw new IllegalArgumentException("Bad ISO date: " + s); }
    }
    private static final DateTimeFormatter FR = DateTimeFormatter.ofPattern("d/M/uuuu");
    public static LocalDate fr(String s) {
        if (s == null || s.isBlank()) return null;
        String d = s.strip().split("\\s+")[0];
        try { return LocalDate.parse(d, FR); } catch (Exception e) { throw new IllegalArgumentException("Bad day-first date: " + s); }
    }
    /** LinkedIn "10/23/26, 8:18 AM" (PST/PDT civil label); the civil date is retained as supplied. */
    public static LocalDate us(String s) {
        if (s == null || s.isBlank()) return null;
        String d = s.strip().split(",")[0].trim();
        try { return LocalDate.parse(d, DateTimeFormatter.ofPattern("M/d/uu")); }
        catch (Exception e) { try { return LocalDate.parse(d, DateTimeFormatter.ofPattern("M/d/uuuu")); } catch (Exception e2) { throw new IllegalArgumentException("Bad US date: " + s); } }
    }
    public static java.math.BigDecimal dec(String s) {
        if (s == null || s.isBlank()) return null;
        try { return new java.math.BigDecimal(s.strip().replace(",", ".")); } catch (Exception e) { throw new IllegalArgumentException("Bad number: " + s); }
    }
    /** hh:mm:ss -> hours; numeric kept as decimal hours. */
    public static java.math.BigDecimal clock(String s) {
        if (s == null || s.isBlank()) return null;
        s = s.strip();
        if (s.contains(":")) {
            String[] p = s.split(":");
            try {
                double h = Double.parseDouble(p[0]) + (p.length > 1 ? Double.parseDouble(p[1]) / 60 : 0) + (p.length > 2 ? Double.parseDouble(p[2]) / 3600 : 0);
                return java.math.BigDecimal.valueOf(h);
            } catch (Exception e) { throw new IllegalArgumentException("Bad duration: " + s); }
        }
        return dec(s);
    }
    public static Boolean bool(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.strip().toLowerCase();
        if (t.equals("true") || t.equals("1") || t.equals("yes")) return true;
        if (t.equals("false") || t.equals("0") || t.equals("no")) return false;
        throw new IllegalArgumentException("Bad boolean: " + s);
    }
    public static String email(String s) { return s == null || s.isBlank() ? null : s.strip().toLowerCase(); }
}
