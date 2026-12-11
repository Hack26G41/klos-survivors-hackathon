package com.klx.learninghub.security;

import org.junit.jupiter.api.Test;

import java.time.*;

import static org.junit.jupiter.api.Assertions.*;

class LoginThrottleTest {
    static class Mutable extends Clock {
        Instant now = Instant.parse("2026-12-10T10:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId z) { return this; }
        public Instant instant() { return now; }
    }

    @Test void blocksAfterFiveFailuresAndReleasesAfterTheWindow() {
        var clk = new Mutable(); var t = new LoginThrottle(clk);
        for (int i = 0; i < 4; i++) { t.failure("a@x", "1.1.1.1"); assertEquals(0, t.retryAfterSeconds("a@x", "1.1.1.1")); }
        t.failure("a@x", "1.1.1.1");
        long wait = t.retryAfterSeconds("a@x", "1.1.1.1");
        assertTrue(wait > 0 && wait <= LoginThrottle.WINDOW_SECONDS);
        clk.now = clk.now.plusSeconds(LoginThrottle.WINDOW_SECONDS + 1);
        assertEquals(0, t.retryAfterSeconds("a@x", "1.1.1.1"));
    }

    @Test void loginKeyIsCaseInsensitiveAndPerAddress() {
        var t = new LoginThrottle(new Mutable());
        for (int i = 0; i < 5; i++) t.failure("A@X", "1.1.1.1");
        assertTrue(t.retryAfterSeconds("a@x", "1.1.1.1") > 0);
        assertEquals(0, t.retryAfterSeconds("a@x", "2.2.2.2"), "another address is not locked out");
        assertEquals(0, t.retryAfterSeconds("b@x", "1.1.1.1"), "another login is not locked out");
    }

    @Test void successClearsTheCounter() {
        var t = new LoginThrottle(new Mutable());
        for (int i = 0; i < 4; i++) t.failure("a@x", "1.1.1.1");
        t.success("a@x", "1.1.1.1");
        for (int i = 0; i < 4; i++) t.failure("a@x", "1.1.1.1");
        assertEquals(0, t.retryAfterSeconds("a@x", "1.1.1.1"));
    }

    @Test void sprayingManyLoginsFromOneAddressIsSlowed() {
        var t = new LoginThrottle(new Mutable());
        for (int i = 0; i < LoginThrottle.MAX_FAILURES_PER_ADDRESS; i++) t.failure("user" + i, "9.9.9.9");
        assertTrue(t.retryAfterSeconds("brand-new", "9.9.9.9") > 0);
    }
}
