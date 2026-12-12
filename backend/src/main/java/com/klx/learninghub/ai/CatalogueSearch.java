package com.klx.learninghub.ai;

import com.klx.learninghub.domain.Model.Course;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Word-based catalogue matching. Each query word must start a word in the title or category ("docker" matches
 * "Dockerize"), accents and case are ignored, and title matches rank before category matches. When no course has
 * every word, courses with the most matching words are returned instead, so "docker kubernetes" still finds Docker.
 */
public final class CatalogueSearch {
    private CatalogueSearch() {}

    private static final Pattern SPLIT = Pattern.compile("[^\\p{L}\\p{N}#+]+");

    public static List<String> words(String query) {
        if (query == null) return List.of();
        List<String> out = new ArrayList<>();
        for (String w : SPLIT.split(fold(query))) if (!w.isBlank() && !out.contains(w)) out.add(w);
        return out;
    }

    /** Orderable courses only are expected; an empty query keeps the input order. */
    public static List<Course> rank(Collection<Course> courses, String query) {
        List<String> words = words(query);
        if (words.isEmpty()) return List.copyOf(courses);
        List<Pattern> pats = words.stream().map(w -> Pattern.compile("(^|[^\\p{L}\\p{N}])" + Pattern.quote(w))).toList();
        record Hit(Course c, int matched, int score) {}
        List<Hit> hits = new ArrayList<>();
        for (Course c : courses) {
            String title = fold(c.title()), cat = fold(c.category());
            int matched = 0, score = 0;
            for (Pattern p : pats) {
                boolean t = p.matcher(title).find(), k = p.matcher(cat).find();
                if (t || k) matched++;
                score += (t ? 3 : 0) + (k ? 1 : 0);
            }
            if (matched > 0) hits.add(new Hit(c, matched, score));
        }
        int best = hits.stream().mapToInt(Hit::matched).max().orElse(0);
        return hits.stream().filter(h -> h.matched() == best)
                .sorted(Comparator.comparingInt(Hit::score).reversed().thenComparing(h -> String.valueOf(h.c().title()), String.CASE_INSENSITIVE_ORDER))
                .map(Hit::c).toList();
    }

    static String fold(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
