package com.klx.learninghub.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClientAddressTest {
    @Test void behindOurProxyTheLastForwardedEntryIsTheClient() {
        assertEquals("203.0.113.9", ClientAddress.resolve("172.18.0.3", "203.0.113.9"));
        assertEquals("203.0.113.9", ClientAddress.resolve("10.0.0.5", "1.2.3.4, 203.0.113.9"), "entries before the proxy's own are client-supplied");
    }
    @Test void aDirectCallerCannotSpoofItsAddress() {
        assertEquals("198.51.100.7", ClientAddress.resolve("198.51.100.7", "1.1.1.1"));
    }
    @Test void withoutAHeaderThePeerIsUsed() {
        assertEquals("172.18.0.3", ClientAddress.resolve("172.18.0.3", null));
        assertEquals("127.0.0.1", ClientAddress.resolve("127.0.0.1", " "));
    }
    @Test void garbageIsNotTrustedAsAHost() {
        assertFalse(ClientAddress.isInternal("evil.example.com"));
        assertEquals("unknown", ClientAddress.resolve(null, "1.1.1.1"));
    }
    @Test void blockedAttemptsAreNoticedOncePerWindow() {
        var t = new LoginThrottle();
        assertTrue(t.firstBlockNotice("a", "1.1.1.1"));
        assertFalse(t.firstBlockNotice("a", "1.1.1.1"));
        assertTrue(t.firstBlockNotice("b", "1.1.1.1"));
    }
}
