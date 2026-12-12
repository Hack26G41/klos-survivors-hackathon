package com.klx.learninghub.common;

import tools.jackson.databind.json.JsonMapper;

public final class Json {
    public static final JsonMapper MAPPER = JsonMapper.builder().build();
    private Json() {}
    public static String write(Object o) {
        try { return MAPPER.writeValueAsString(o); } catch (Exception e) { throw new IllegalStateException(e); }
    }
    public static <T> T read(String s, Class<T> c) {
        try { return MAPPER.readValue(s, c); } catch (Exception e) { throw new IllegalArgumentException(e); }
    }
}
