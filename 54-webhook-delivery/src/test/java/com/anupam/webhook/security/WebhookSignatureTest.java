package com.anupam.webhook.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for signing and verification. No database or Docker needed. */
class WebhookSignatureTest {

    private static final Instant NOW = Instant.parse("2025-01-15T10:30:00Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final WebhookSigner signer = new WebhookSigner();
    private final WebhookVerifier verifier = new WebhookVerifier(clock);
    private final String ts = String.valueOf(NOW.getEpochSecond());
    private final String body = "{\"id\":\"1\",\"data\":{\"total_cents\":4599}}";

    /** HMAC-SHA256("key", "The quick brown fox jumps over the lazy dog") is a published test vector. */
    @Test
    void matchesKnownHmacVector() {
        assertThat(WebhookSigner.hmacHex("key", "The quick brown fox jumps over the lazy dog"))
                .isEqualTo("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8");
    }

    @Test
    void validSignatureVerifies() {
        String header = signer.signatureHeader(ts, body, "secret-1", null);
        assertThat(header).startsWith("v1=").doesNotContain(",");
        assertThat(verifier.verify(ts, header, body, List.of("secret-1"))).isTrue();
    }

    @Test
    void tamperedBodyFails() {
        String header = signer.signatureHeader(ts, body, "secret-1", null);
        assertThat(verifier.verify(ts, header, body.replace("4599", "1"), List.of("secret-1"))).isFalse();
    }

    @Test
    void wrongSecretFails() {
        String header = signer.signatureHeader(ts, body, "secret-1", null);
        assertThat(verifier.verify(ts, header, body, List.of("other"))).isFalse();
    }

    @Test
    void staleTimestampFailsEvenWithValidSignature() {
        String stale = String.valueOf(NOW.getEpochSecond() - 301);
        String header = signer.signatureHeader(stale, body, "secret-1", null);
        assertThat(verifier.verify(stale, header, body, List.of("secret-1"))).isFalse();
    }

    @Test
    void futureTimestampBeyondToleranceFails() {
        String future = String.valueOf(NOW.getEpochSecond() + 301);
        String header = signer.signatureHeader(future, body, "secret-1", null);
        assertThat(verifier.verify(future, header, body, List.of("secret-1"))).isFalse();
    }

    @Test
    void timestampInsideWindowPasses() {
        String recent = String.valueOf(NOW.getEpochSecond() - 299);
        String header = signer.signatureHeader(recent, body, "secret-1", null);
        assertThat(verifier.verify(recent, header, body, List.of("secret-1"))).isTrue();
    }

    @Test
    void timestampIsPartOfTheSignedString() {
        String header = signer.signatureHeader(ts, body, "secret-1", null);
        String otherTs = String.valueOf(NOW.getEpochSecond() + 1);
        assertThat(verifier.verify(otherTs, header, body, List.of("secret-1"))).isFalse();
    }

    @Test
    void rotationEmitsTwoSignaturesAndEitherSecretVerifies() {
        String header = signer.signatureHeader(ts, body, "new", "old");
        assertThat(header.split(",")).hasSize(2);
        assertThat(verifier.verify(ts, header, body, List.of("old"))).isTrue();
        assertThat(verifier.verify(ts, header, body, List.of("new"))).isTrue();
    }

    @Test
    void malformedInputsFailClosed() {
        String header = signer.signatureHeader(ts, body, "secret-1", null);
        assertThat(verifier.verify("abc", header, body, List.of("secret-1"))).isFalse();
        assertThat(verifier.verify(null, header, body, List.of("secret-1"))).isFalse();
        assertThat(verifier.verify(ts, "garbage", body, List.of("secret-1"))).isFalse();
        assertThat(verifier.verify(ts, null, body, List.of("secret-1"))).isFalse();
    }

    @Test
    void generatedSecretsAreUniqueAndPrefixed() {
        String a = WebhookSecrets.newSecret();
        assertThat(a).startsWith("whsec_").hasSizeGreaterThan(40);
        assertThat(a).isNotEqualTo(WebhookSecrets.newSecret());
    }
}
