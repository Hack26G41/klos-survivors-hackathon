package com.klx.learninghub.security;

import jakarta.servlet.http.HttpServletRequest;

import java.net.InetAddress;

/**
 * The caller's address for rate limiting. Behind the bundled nginx every connection comes from the proxy, so the proxy's own address
 * would make all users look like one. Forwarded headers are believed only when the direct peer is a private/loopback address (our proxy),
 * and only the LAST entry is used: that is the one the proxy appended, whereas earlier entries are whatever the client sent.
 */
public final class ClientAddress {
    private ClientAddress() {}

    public static String of(HttpServletRequest r) { return resolve(r.getRemoteAddr(), r.getHeader("X-Forwarded-For")); }

    static String resolve(String peer, String xff) {
        if (peer != null && isInternal(peer) && xff != null && !xff.isBlank()) {
            String[] parts = xff.split(",");
            String last = parts[parts.length - 1].trim();
            if (!last.isEmpty() && last.length() <= 45) return last;
        }
        return peer == null ? "unknown" : peer;
    }

    static boolean isInternal(String ip) {
        try {
            if (!ip.matches("[0-9a-fA-F:.]+")) return false;
            InetAddress a = InetAddress.getByName(ip);
            return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || (ip.toLowerCase().startsWith("fc") || ip.toLowerCase().startsWith("fd"));
        } catch (Exception e) { return false; }
    }
}
