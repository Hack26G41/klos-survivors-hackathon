package com.klx.learninghub.ai;

import com.klx.learninghub.domain.Model.Course;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class CatalogueSearch {
    private static final Pattern PRICE = Pattern.compile("\\b(free|paid)\\b");
    private static final Pattern HOURS = Pattern.compile(
            "\\b(under|less than|up to|at most|within)\\s+(\\d{1,3}(?:[.,]\\d{1,2})?)\\s*(?:hours?|hrs?|h)\\b");
    private static final Pattern OPTION = Pattern.compile(
            "(?:(?:i want|i would like|i d like|i ll take|i will take|let s go with|please|request|select|choose|take) )?"
                    + "(?:the )?(?:option )?(first|second|third|fourth|fifth|last|[1-5])(?: (?:one|course|option))?(?: please)?");
    private static final Pattern ONLY_MATCH = Pattern.compile(
            "(?:(?:request|choose|select|take|i want|i d like) )?(?:(?:this|that) (?:one|course)|the only one)(?: please)?");
    private static final Pattern TOPIC_WORDS = Pattern.compile("\\b(?:please|only|ones?|courses?|trainings?|"
            + "i|d|like|want|prefer|would|a|an|the|this|that|of|for|to|is|are|which|what|about|with|"
            + "how|do|you|have|any|me|show|find|can|could|give|just|something|more|actually|instead)\\b");
    private static final Pattern EXPLICIT_REFINEMENT = Pattern.compile(
            "^(?:only |just |for |with |how about |what about |i (?:prefer|want) |i d like |something )|"
                    + "\\b(?:ones?|options?|beginner\\w*|advanced)\\b");
    private static final Set<String> INTRODUCTORY = Set.of("beginner", "beginners", "basic", "basics", "foundations",
            "fundamentals", "introduction", "introductory", "essentials");
    private static final Set<String> LEVEL_TERMS = Set.of("beginner", "beginners", "intermediate", "advanced");
    private static final int MAX_QUERY = 240;

    record Query(String terms, String price, BigDecimal maxHours, Boolean hoursExclusive) {
        Query { hoursExclusive = Boolean.TRUE.equals(hoursExclusive); }
        Query(String terms) { this(terms, null, null, false); }
    }

    private CatalogueSearch() {}

    static Query refine(Query previous, String question) {
        if (question.length() > MAX_QUERY || question.contains("@")) return null;
        var duration = HOURS.matcher(question.toLowerCase(Locale.ROOT));
        boolean hasDuration = duration.find();
        BigDecimal maxHours = hasDuration ? new BigDecimal(duration.group(2).replace(',', '.')) : previous.maxHours();
        boolean hoursExclusive = hasDuration ? Set.of("under", "less than").contains(duration.group(1)) : previous.hoursExclusive();
        String text = normalize(duration.replaceAll(" "));
        var priceFilter = PRICE.matcher(text);
        boolean hasPrice = priceFilter.find();
        String price = hasPrice ? priceFilter.group(1) : previous.price();
        String terms = TOPIC_WORDS.matcher(priceFilter.replaceAll(" ")).replaceAll(" ").replaceAll("\\s+", " ").strip();
        boolean hasFilter = hasDuration || hasPrice;
        boolean explicit = EXPLICIT_REFINEMENT.matcher(text).find();
        if (!hasFilter && !explicit && (text.split(" ").length > 3 || text.matches("^(?:what|which|when|who|where|why|how|can|could|my)\\b.*"))) {
            return null;
        }
        List<String> added = words(terms);
        Stream<String> current = words(previous.terms()).stream();
        if (added.stream().anyMatch(LEVEL_TERMS::contains)) current = current.filter(term -> !LEVEL_TERMS.contains(term));
        String combined = String.join(" ", Stream.concat(current, added.stream()).distinct().toList());
        if (combined.length() > MAX_QUERY || (!hasFilter && combined.equals(normalize(previous.terms())))) return null;
        return new Query(combined, price, maxHours, hoursExclusive);
    }

    /** Returns null for a message that does not select a displayed option. */
    static Integer selection(String question, int shown) {
        String text = normalize(question);
        if (ONLY_MATCH.matcher(text).matches()) return shown == 1 ? 0 : -1;
        var option = OPTION.matcher(text);
        if (!option.matches()) return null;
        return switch (option.group(1)) {
            case "first", "1" -> 0;
            case "second", "2" -> 1;
            case "third", "3" -> 2;
            case "fourth", "4" -> 3;
            case "fifth", "5" -> 4;
            default -> shown - 1;
        };
    }

    static List<Course> matches(Stream<Course> courses, Query query) {
        List<String> terms = words(query.terms());
        String phrase = String.join(" ", terms);
        var ranked = courses.filter(Course::active)
                .filter(course -> matchesFilters(course, query))
                .map(course -> new RankedCourse(course, rank(course, terms, phrase)))
                .filter(match -> match.rank() >= 0)
                .sorted(Comparator.comparingInt(RankedCourse::rank).reversed().thenComparing(match -> match.course().courseId()))
                .toList();
        // A complete, exact title is a stronger selection than titles containing the same words.
        boolean exact = terms.size() > 1 && !ranked.isEmpty() && ranked.getFirst().rank() == 3;
        return ranked.stream().filter(match -> !exact || match.rank() == 3).map(RankedCourse::course).toList();
    }

    private record RankedCourse(Course course, int rank) {}

    private static boolean matchesFilters(Course course, Query query) {
        if (query.maxHours() != null) {
            if (course.hours() == null) return false;
            int duration = course.hours().compareTo(query.maxHours());
            if (duration > 0 || (duration == 0 && query.hoursExclusive())) return false;
        }
        if (query.price() == null) return true;
        return course.cost() != null && ("free".equals(query.price()) ? course.cost().signum() == 0 : course.cost().signum() > 0);
    }

    private static int rank(Course course, List<String> terms, String phrase) {
        if (terms.isEmpty()) return 0;
        String title = normalize(course.title());
        if (title.equals(phrase) || course.courseId().equalsIgnoreCase(phrase)) return 3;
        if (title.contains(phrase)) return 2;
        List<String> titleWords = words(title);
        if (terms.stream().allMatch(term -> containsTerm(titleWords, term))) return 1;
        // Keep category and provider searches available for catalogue discovery.
        List<String> catalogueWords = words(title + " " + course.category() + " " + course.provider());
        return terms.stream().allMatch(term -> containsTerm(catalogueWords, term)) ? 0 : -1;
    }

    private static boolean containsTerm(List<String> words, String term) {
        if ("beginner".equals(term) || "beginners".equals(term)) return words.stream().anyMatch(INTRODUCTORY::contains);
        return words.stream().anyMatch(word -> word.equals(term) || (term.length() >= 4 && word.startsWith(term)));
    }

    private static List<String> words(String text) {
        String normalized = normalize(text);
        return normalized.isEmpty() ? List.of() : Arrays.asList(normalized.split(" "));
    }

    static String normalize(String text) {
        return Normalizer.normalize(Objects.toString(text, ""), Normalizer.Form.NFKD).toLowerCase(Locale.ROOT)
                .replaceAll("\\p{M}+", "").replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }
}
