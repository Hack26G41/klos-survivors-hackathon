package com.klx.learninghub.common;

import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.function.Supplier;

/** Keys are scoped per actor, role and operation; a replay with different arguments fails with 409. */
@Service
public class Idempotency {
    private final JdbcTemplate jdbc;
    public Idempotency(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @SuppressWarnings("unchecked")
    public <T> T run(Caller c, String op, String key, Object request, Supplier<T> action) {
        if (key == null || key.isBlank()) return action.get();
        String actor = c.employeeId() + ":" + c.role();
        String hash = sha(Json.write(request));
        var rows = jdbc.queryForList("select request_hash, response from idempotency_key where actor = ? and operation = ? and key = ?", actor, op, key);
        if (!rows.isEmpty()) {
            if (!rows.get(0).get("request_hash").equals(hash)) throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED", "Idempotency key was used with different arguments");
            return (T) Json.read((String) rows.get(0).get("response"), Object.class);
        }
        T out = action.get();
        jdbc.update("insert into idempotency_key(actor, operation, key, request_hash, response) values (?,?,?,?,?) on conflict do nothing", actor, op, key, hash, Json.write(out));
        return out;
    }
    private static String sha(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
