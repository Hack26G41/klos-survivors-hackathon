package com.klx.learninghub.security;

import com.klx.learninghub.common.ApiException;
import java.util.Arrays;
import java.util.UUID;

/** Verified principal: exactly one selected role per session. */
public record Caller(UUID userId, UUID employeeId, UUID sessionId, String role) {
    public boolean is(String r) { return role.equals(r); }
    public Caller require(String... roles) {
        if (!Arrays.asList(roles).contains(role)) throw ApiException.forbidden();
        return this;
    }
    public String id() { return employeeId.toString(); }
}
