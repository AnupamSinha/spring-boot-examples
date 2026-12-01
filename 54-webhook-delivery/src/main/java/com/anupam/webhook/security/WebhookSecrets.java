package com.anupam.webhook.security;

import java.security.SecureRandom;
import java.util.Base64;

/** Generates signing secrets. */
public final class WebhookSecrets {

    private static final SecureRandom RANDOM = new SecureRandom();

    private WebhookSecrets() {
    }

    /** Returns a new random secret with 256 bits of entropy, prefixed {@code whsec_}. */
    public static String newSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "whsec_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
