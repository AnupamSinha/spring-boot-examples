package com.anupam.globalratelimiter.web;

import jakarta.servlet.http.HttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Derives the limiter tag of a request. An {@code X-API-Key} header is hashed with SHA-256 so the
 * raw credential never appears in Redis keys or logs. Without one, the remote address is used.
 *
 * <p>{@code getRemoteAddr()} is only the real client address if the server sees it. Behind a
 * proxy, configure {@code server.forward-headers-strategy} for trusted proxies. This class never
 * reads {@code X-Forwarded-For} itself.</p>
 *
 * @author Anupam
 */
public final class ClientIdentifier {

    private ClientIdentifier() {
    }

    /**
     * Returns the tag for a request, free of braces so it is safe inside a Redis hash tag.
     *
     * @param request the request
     * @return the tag
     */
    public static String tagFor(HttpServletRequest request) {
        String apiKey = request.getHeader("X-API-Key");
        if (apiKey != null && !apiKey.isBlank()) {
            return "key:" + sha256Hex(apiKey);
        }
        String addr = request.getRemoteAddr();
        return "ip:" + (addr == null ? "unknown" : addr.replace("{", "").replace("}", ""));
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
