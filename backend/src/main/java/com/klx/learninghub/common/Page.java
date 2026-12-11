package com.klx.learninghub.common;

import java.util.*;
import java.util.function.Function;

public record Page<T>(List<T> items, int page, int size, int total) {
    public static int size(Integer s) {
        if (s == null) return 25;
        if (s < 1 || s > 100) throw ApiException.bad("BAD_PAGE_SIZE", "size must be between 1 and 100");
        return s;
    }
    public static int page(Integer p) {
        if (p == null) return 0;
        if (p < 0) throw ApiException.bad("BAD_PAGE", "page must be >= 0");
        return p;
    }
    public static <T> Page<T> of(List<T> all, Integer page, Integer size) {
        int sz = size(size), pg = page(page);
        int from = Math.min(pg * sz, all.size()), to = Math.min(from + sz, all.size());
        return new Page<>(new ArrayList<>(all.subList(from, to)), pg, sz, all.size());
    }
    /** Allow-listed sort. Immutable id tie-breaker is applied by the caller's base ordering (stable sort). */
    public static <T> void sort(List<T> list, String sort, String dir, Map<String, Comparator<T>> allowed) {
        if (sort == null) return;
        Comparator<T> c = allowed.get(sort);
        if (c == null) throw ApiException.bad("BAD_SORT", "Unsupported sort field " + sort);
        if (dir != null && !dir.equals("asc") && !dir.equals("desc")) throw ApiException.bad("BAD_SORT", "dir must be asc or desc");
        list.sort("desc".equals(dir) ? c.reversed() : c);
    }
}
