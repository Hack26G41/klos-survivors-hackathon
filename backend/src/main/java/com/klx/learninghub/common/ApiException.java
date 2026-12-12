package com.klx.learninghub.common;

import org.springframework.http.HttpStatus;
import java.util.Map;

/** Business error rendered as application/problem+json with a stable machine code. */
public class ApiException extends RuntimeException {
    public final HttpStatus status;
    public final String code;
    public final Map<String, String> fields;

    public ApiException(HttpStatus status, String code, String message) { this(status, code, message, Map.of()); }

    public ApiException(HttpStatus status, String code, String message, Map<String, String> fields) {
        super(message); this.status = status; this.code = code; this.fields = fields;
    }
    public static ApiException notFound() { return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found"); }
    public static ApiException forbidden() { return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Action not permitted for the selected role"); }
    public static ApiException bad(String code, String msg) { return new ApiException(HttpStatus.BAD_REQUEST, code, msg); }
    public static ApiException invalid(String code, String msg) { return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, msg); }
    public static ApiException conflict(String code, String msg) { return new ApiException(HttpStatus.CONFLICT, code, msg); }
}
