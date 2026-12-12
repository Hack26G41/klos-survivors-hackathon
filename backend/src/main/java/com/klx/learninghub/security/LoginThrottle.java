package com.klx.learninghub.security;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window limiter for failed sign-ins. Keyed by login + client address, so one person mistyping cannot lock another out,
 * and a second, wider key per address slows password spraying across many logins. In-memory: a restart clears it (flagged in the changelog).
 */
@Component
public class LoginThrottle {
    public static final int MAX_FAILURES = 5;            // per login+address
    public static final int MAX_FAILURES_PER_ADDRESS = 30;
    public static final long WINDOW_SECONDS = 15 * 60;

    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Long>> failures = new ConcurrentHashMap<>();

    public LoginThrottle() { this(Clock.systemUTC()); }
    LoginThrottle(Clock clock) { this.clock = clock; }

    private static String k1(String login, String addr) { return "u|" + (login == null ? "" : login.trim().toLowerCase()) + "|" + addr; }
    private static String k2(String addr) { return "a|" + addr; }

    /** Seconds until another attempt is allowed, or 0 when not blocked. */
    public long retryAfterSeconds(String login, String addr) {
        return Math.max(retry(k1(login, addr), MAX_FAILURES), retry(k2(addr), MAX_FAILURES_PER_ADDRESS));
    }

    public void failure(String login, String addr) {
        add(k1(login, addr)); add(k2(addr));
        if (failures.size() > 10_000) prune();
    }

    /** True once per window per login+address, so a flood of blocked attempts writes one audit row, not millions. */
    public boolean firstBlockNotice(String login, String addr) {
        long now = clock.millis() / 1000;
        Long prev = noticed.put(k1(login, addr), now);
        return prev == null || prev <= now - WINDOW_SECONDS;
    }
    private final ConcurrentHashMap<String, Long> noticed = new ConcurrentHashMap<>();

    private void prune() {
        long now = clock.millis() / 1000;
        failures.entrySet().removeIf(e -> { synchronized (e.getValue()) { return e.getValue().isEmpty() || e.getValue().peekLast() <= now - WINDOW_SECONDS; } });
        noticed.entrySet().removeIf(e -> e.getValue() <= now - WINDOW_SECONDS);
    }

    public void success(String login, String addr) { failures.remove(k1(login, addr)); }

    private long retry(String key, int max) {
        Deque<Long> d = failures.get(key);
        if (d == null) return 0;
        synchronized (d) {
            long now = clock.millis() / 1000;
            while (!d.isEmpty() && d.peekFirst() <= now - WINDOW_SECONDS) d.pollFirst();
            if (d.size() < max) return 0;
            // blocked until the oldest failure that counts leaves the window
            return Math.max(1, d.peekFirst() + WINDOW_SECONDS - now);
        }
    }

    private void add(String key) {
        Deque<Long> d = failures.computeIfAbsent(key, x -> new ArrayDeque<>());
        synchronized (d) { d.addLast(clock.millis() / 1000); while (d.size() > 100) d.pollFirst(); }
    }
}
