package com.anupam.webhook.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;

/** Consumer-side helper: verifies signature and timestamp against the raw request body. */
public class WebhookVerifier {

    private static final long TOLERANCE_SECONDS = 300;

    private final Clock clock;

    /** Creates a verifier that reads the current time from {@code clock}. */
    public WebhookVerifier(Clock clock) {
        this.clock = clock;
    }

    /**
     * Returns true if the timestamp is within five minutes of now and any {@code v1=} signature
     * matches an HMAC computed with any of the given secrets. Comparison is constant-time.
     */
    public boolean verify(String timestampHeader, String signatureHeader, String rawBody, List<String> secrets) {
        if (timestampHeader == null || signatureHeader == null || rawBody == null) {
            return false;
        }
        long timestamp;
        try {
            timestamp = Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        if (Math.abs(clock.instant().getEpochSecond() - timestamp) > TOLERANCE_SECONDS) {
            return false;
        }

        String signedPayload = timestampHeader.trim() + "." + rawBody;
        List<String> received = Arrays.stream(signatureHeader.split(","))
                .map(String::trim)
                .filter(p -> p.startsWith("v1="))
                .map(p -> p.substring(3))
                .toList();

        boolean valid = false;
        for (String secret : secrets) {
            byte[] expected = WebhookSigner.hmacHex(secret, signedPayload).getBytes(StandardCharsets.UTF_8);
            for (String candidate : received) {
                // No early exit: every comparison runs
                valid |= MessageDigest.isEqual(expected, candidate.getBytes(StandardCharsets.UTF_8));
            }
        }
        return valid;
    }
}
