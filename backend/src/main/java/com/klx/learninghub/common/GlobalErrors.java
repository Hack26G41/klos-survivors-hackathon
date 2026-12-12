package com.klx.learninghub.common;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.http.converter.HttpMessageNotReadableException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestControllerAdvice
public class GlobalErrors {
    private static final Logger log = LoggerFactory.getLogger(GlobalErrors.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, Object>> api(ApiException e, HttpServletRequest r) {
        return body(e.status, e.code, e.getMessage(), e.fields, r);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, IllegalArgumentException.class})
    ResponseEntity<Map<String, Object>> malformed(Exception e, HttpServletRequest r) {
        return body(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Malformed request", Map.of(), r);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> other(Exception e, HttpServletRequest r) throws Exception {
        if (e instanceof org.springframework.security.access.AccessDeniedException
                || e instanceof org.springframework.web.servlet.resource.NoResourceFoundException
                || e instanceof org.springframework.web.HttpRequestMethodNotSupportedException
                || e instanceof org.springframework.web.multipart.MultipartException) {
            if (e instanceof org.springframework.web.servlet.resource.NoResourceFoundException)
                return body(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found", Map.of(), r);
            if (e instanceof org.springframework.web.HttpRequestMethodNotSupportedException)
                return body(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "Method not allowed", Map.of(), r);
            if (e instanceof org.springframework.web.multipart.MultipartException)
                return body(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Malformed upload", Map.of(), r);
            throw e;
        }
        String cid = UUID.randomUUID().toString();
        log.error("Unhandled error cid={}", cid, e);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Unexpected error (correlation " + cid + ")", Map.of(), r);
    }

    private ResponseEntity<Map<String, Object>> body(HttpStatus s, String code, String msg, Map<String, String> fields, HttpServletRequest r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "urn:klx:error:" + code);
        m.put("title", s.getReasonPhrase());
        m.put("status", s.value());
        m.put("code", code);
        m.put("detail", msg);
        m.put("correlationId", UUID.randomUUID().toString());
        if (!fields.isEmpty()) m.put("fieldErrors", fields);
        return ResponseEntity.status(s).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(m);
    }
}
