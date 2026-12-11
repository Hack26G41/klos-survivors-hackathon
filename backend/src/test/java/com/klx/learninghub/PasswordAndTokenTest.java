package com.klx.learninghub;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

class PasswordAndTokenTest {
    @Test void bcryptHashesDoNotLeakThePassword() {
        var enc = new BCryptPasswordEncoder();
        String h = enc.encode("Demo!2026");
        assertNotEquals("Demo!2026", h);
        assertTrue(enc.matches("Demo!2026", h));
        assertFalse(enc.matches("demo!2026", h));
    }
}
