package com.klx.learninghub.security;

import com.klx.learninghub.common.*;
import jakarta.servlet.http.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    static final String COOKIE = "klx_refresh";
    private final JdbcTemplate jdbc; private final PasswordEncoder enc; private final TokenService tokens;
    private final Props props; private final AuditService audit; private final LoginThrottle throttle;
    private final SecureRandom rnd = new SecureRandom();

    public AuthController(JdbcTemplate jdbc, PasswordEncoder enc, TokenService tokens, Props props, AuditService audit, LoginThrottle throttle) {
        this.jdbc = jdbc; this.enc = enc; this.tokens = tokens; this.props = props; this.audit = audit; this.throttle = throttle;
    }

    public record LoginRequest(String login, String password, String role) {}

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody LoginRequest req, HttpServletRequest http, HttpServletResponse res) {
        if (req == null || req.login() == null || req.password() == null || req.role() == null)
            throw ApiException.bad("MALFORMED_REQUEST", "login, password and role are required");
        if (req.login().length() > 254 || req.password().length() > 256) throw ApiException.bad("MALFORMED_REQUEST", "login or password is too long");
        String addr = ClientAddress.of(http);
        long wait = throttle.retryAfterSeconds(req.login(), addr);
        if (wait > 0) {
            if (throttle.firstBlockNotice(req.login(), addr)) audit.record(null, "LOGIN", "user", req.login(), "DENIED", null, Map.of("reason", "RATE_LIMITED", "retryAfterSeconds", wait), null);
            res.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(wait));
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS", "Too many failed sign-in attempts. Try again in " + ((wait + 59) / 60) + " minute(s).");
        }
        var rows = jdbc.queryForList("select id, employee_id, password_hash from user_account where lower(login) = lower(?)", req.login().trim());
        Map<String, Object> u = rows.isEmpty() ? null : rows.get(0);
        // constant-ish work to avoid user enumeration
        boolean pass = u != null ? enc.matches(req.password(), (String) u.get("password_hash")) : enc.matches(req.password(), "$2a$10$7EqJtq98hPqEX7fNZaFWoOhi5BGzqWoHyy7yG6l9M2wDIuLbXUu6e") && false;
        if (!pass) {
            throttle.failure(req.login(), addr);
            audit.record(null, "LOGIN", "user", req.login(), "DENIED", null, Map.of("reason", "INVALID_CREDENTIALS"), null);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        UUID uid = (UUID) u.get("id");
        List<String> roles = jdbc.queryForList("select role from user_role where user_id = ? order by role", String.class, uid);
        if (!roles.contains(req.role())) {
            throttle.failure(req.login(), addr);
            audit.record(null, "LOGIN", "user", req.login(), "DENIED", null, Map.of("reason", "ROLE_NOT_ALLOWED", "role", req.role()), null);
            throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_NOT_ALLOWED", "Role not allowed for this user");
        }
        throttle.success(req.login(), addr);
        return open(uid, (UUID) u.get("employee_id"), req.role(), roles, UUID.randomUUID(), null, res);
    }

    private Map<String, Object> open(UUID uid, UUID eid, String role, List<String> roles, UUID family, java.time.OffsetDateTime startedAt, HttpServletResponse res) {
        UUID sid = UUID.randomUUID();
        String refresh = newToken();
        // startedAt is carried over a role switch, so switching roles cannot restart the absolute session cap
        jdbc.update("insert into user_session(id, user_id, role, refresh_hash, family_id, created_at, expires_at) values (?,?,?,?,?, coalesce(?, now()), least(now() + (? || ' hours')::interval, coalesce(?, now()) + (? || ' hours')::interval))",
                sid, uid, role, hash(refresh), family, startedAt, String.valueOf(props.refreshTtlHours), startedAt, String.valueOf(SESSION_MAX_HOURS));
        cookie(res, refresh, props.refreshTtlHours * 3600);
        Caller c = new Caller(uid, eid, sid, role);
        audit.record(c, "LOGIN", "session", sid.toString(), null, Map.of("role", role));
        return response(uid, eid, sid, role, roles);
    }

    private Map<String, Object> response(UUID uid, UUID eid, UUID sid, String role, List<String> roles) {
        var emp = jdbc.queryForMap("select full_name, email_klx, business_unit from employee where id = ?", eid);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("accessToken", tokens.issue(uid, eid, sid, role));
        out.put("expiresIn", props.accessTtlMinutes * 60);
        out.put("sessionExpiresAt", jdbc.queryForObject("select expires_at from user_session where id = ?", java.time.OffsetDateTime.class, sid).toInstant().toString());
        out.put("role", role); out.put("roles", roles);
        out.put("user", Map.of("employeeId", eid, "name", emp.get("full_name"), "email", String.valueOf(emp.get("email_klx")), "businessUnit", String.valueOf(emp.get("business_unit"))));
        return out;
    }

    static final int REFRESH_GRACE_SECONDS = 30;

    @PostMapping("/refresh")
    public Map<String, Object> refresh(HttpServletRequest http, HttpServletResponse res) {
        checkOrigin(http);
        String token = cookieValue(http);
        if (token == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "NO_REFRESH", "No refresh cookie");
        String h = hash(token);
        var rows = jdbc.queryForList("select id, user_id, role, family_id, revoked_at, expires_at < now() as expired, refresh_hash, (rotated_at is not null and rotated_at > now() - make_interval(secs => ?)) as in_grace from user_session where refresh_hash = ? or previous_hash = ?", REFRESH_GRACE_SECONDS, h, h);
        if (rows.isEmpty()) throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH", "Invalid refresh token");
        var s = rows.get(0);
        UUID family = (UUID) s.get("family_id");
        boolean current = h.equals(s.get("refresh_hash"));
        if (s.get("revoked_at") != null) { clear(res); throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_REVOKED", "Session was signed out"); }
        // The previous token is accepted for a few seconds (reload during rotation, two tabs). Later reuse is a replay: revoke the family.
        if (!current && !Boolean.TRUE.equals(s.get("in_grace"))) {
            jdbc.update("update user_session set revoked_at = now() where family_id = ? and revoked_at is null", family);
            clear(res);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_REPLAY", "Refresh token replay detected; session revoked");
        }
        if ((Boolean) s.get("expired")) throw new ApiException(HttpStatus.UNAUTHORIZED, "EXPIRED", "Session expired");
        UUID uid = (UUID) s.get("user_id"); String role = (String) s.get("role");
        List<String> roles = jdbc.queryForList("select role from user_role where user_id = ? order by role", String.class, uid);
        if (!roles.contains(role)) throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_REVOKED", "Role no longer allowed");
        // Only the current token rotates, and only by compare-and-swap. A previous token inside the grace window gets an access
        // token but no new cookie and no new window, so grace never extends itself; a concurrent rotation that lost the race behaves the same.
        if (current) {
            String next = newToken();
            int n = jdbc.update("update user_session set previous_hash = refresh_hash, refresh_hash = ?, rotated_at = now() where id = ? and refresh_hash = ?", hash(next), s.get("id"), h);
            if (n == 1) cookie(res, next, props.refreshTtlHours * 3600);
        }
        UUID eid = jdbc.queryForObject("select employee_id from user_account where id = ?", UUID.class, uid);
        return response(uid, eid, (UUID) s.get("id"), role, roles);
    }

    public record SwitchRequest(String role) {}

    /** Explicit role switch: revokes the current session and opens a fresh one with exactly one role. */
    @PostMapping("/switch")
    public Map<String, Object> switchRole(Caller c, @RequestBody SwitchRequest req, HttpServletResponse res) {
        List<String> roles = jdbc.queryForList("select role from user_role where user_id = ? order by role", String.class, c.userId());
        if (req == null || !roles.contains(req.role())) throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_NOT_ALLOWED", "Role not allowed for this user");
        var started = jdbc.queryForObject("select created_at from user_session where id = ?", java.time.OffsetDateTime.class, c.sessionId());
        jdbc.update("update user_session set revoked_at = now() where id = ?", c.sessionId());
        return open(c.userId(), c.employeeId(), req.role(), roles, UUID.randomUUID(), started, res);
    }

    /**
     * "Stay signed in": pushes the session expiry out by the normal lifetime, but never beyond an absolute cap from when the session was opened
     * (so an unattended screen cannot stay signed in forever). Audited.
     */
    @PostMapping("/extend")
    public Map<String, Object> extend(Caller c) {
        int n = jdbc.update("update user_session set expires_at = least(now() + (? || ' hours')::interval, created_at + (? || ' hours')::interval) where id = ? and revoked_at is null and expires_at > now()",
                String.valueOf(props.refreshTtlHours), String.valueOf(SESSION_MAX_HOURS), c.sessionId());
        if (n == 0) throw new ApiException(HttpStatus.UNAUTHORIZED, "EXPIRED", "Session expired");
        audit.record(c, "SESSION_EXTEND", "session", c.sessionId().toString(), null, null);
        return session(c);
    }
    static final int SESSION_MAX_HOURS = 24;

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest http, HttpServletResponse res) {
        checkOrigin(http);
        String token = cookieValue(http);
        if (token != null) jdbc.update("update user_session set revoked_at = now() where family_id in (select family_id from user_session where refresh_hash = ? or previous_hash = ?) and revoked_at is null", hash(token), hash(token));
        var a = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        clear(res);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/session")
    public Map<String, Object> session(Caller c) {
        List<String> roles = jdbc.queryForList("select role from user_role where user_id = ? order by role", String.class, c.userId());
        return response(c.userId(), c.employeeId(), c.sessionId(), c.role(), roles);
    }

    private void checkOrigin(HttpServletRequest http) {
        String o = http.getHeader("Origin");
        if (o != null && !Arrays.asList(props.allowedOrigins.split(",")).contains(o) && !o.equals(http.getScheme() + "://" + http.getHeader("Host")))
            throw new ApiException(HttpStatus.FORBIDDEN, "BAD_ORIGIN", "Origin not allowed");
    }

    private void cookie(HttpServletResponse res, String v, int maxAge) {
        ResponseCookie c = ResponseCookie.from(COOKIE, v).httpOnly(true).secure(props.cookieSecure).sameSite("Strict")
                .path("/api/v1/auth").maxAge(maxAge).build();
        res.addHeader(HttpHeaders.SET_COOKIE, c.toString());
    }
    private void clear(HttpServletResponse res) { cookie(res, "", 0); }
    private String cookieValue(HttpServletRequest r) {
        if (r.getCookies() == null) return null;
        return Arrays.stream(r.getCookies()).filter(c -> COOKIE.equals(c.getName())).map(Cookie::getValue).filter(v -> !v.isBlank()).findFirst().orElse(null);
    }
    private String newToken() { byte[] b = new byte[32]; rnd.nextBytes(b); return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
    static String hash(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}
