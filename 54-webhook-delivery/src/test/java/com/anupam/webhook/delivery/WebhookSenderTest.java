package com.anupam.webhook.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.anupam.webhook.security.BlockedAddressException;
import com.anupam.webhook.security.UrlValidator;
import com.anupam.webhook.security.WebhookSigner;
import com.anupam.webhook.security.WebhookVerifier;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Delivery tests against Spring's MockRestServiceServer. No network, database or Docker. */
class WebhookSenderTest {

    private static final Instant NOW = Instant.parse("2025-01-15T10:30:00Z");
    private static final String URL = "https://consumer.example.com/hook";
    private static final String PAYLOAD = "{\"id\":\"e1\",\"type\":\"order.shipped\",\"data\":{\"total_cents\":4599}}";

    private MockRestServiceServer server;
    private WebhookSender sender;
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        UrlValidator validator = new UrlValidator(host -> {
            throw new AssertionError("sender must not do DNS lookups itself");
        }, false);
        sender = new WebhookSender(builder.build(), new WebhookSigner(), validator, clock);
    }

    private ClaimedDelivery delivery(String url, String previousSecret) {
        return new ClaimedDelivery(7, 3, UUID.fromString("6f1d2c9e-6b0a-4f0e-9a52-0d6c1f6a9d11"),
                "order.shipped", "123", PAYLOAD, 2, 8, url, "2024-01", 10, "whsec_current", previousSecret);
    }

    @Test
    void successfulDeliverySendsSignedHeadersAndExactBody() {
        String[] seen = new String[2];
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(PAYLOAD))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header("X-Webhook-Id", "6f1d2c9e-6b0a-4f0e-9a52-0d6c1f6a9d11"))
                .andExpect(header("X-Webhook-Event", "order.shipped"))
                .andExpect(header("X-Webhook-Version", "2024-01"))
                .andExpect(header("X-Webhook-Attempt", "2"))
                .andExpect(header("X-Webhook-Timestamp", String.valueOf(NOW.getEpochSecond())))
                .andExpect(request -> {
                    seen[0] = request.getHeaders().getFirst("X-Webhook-Timestamp");
                    seen[1] = request.getHeaders().getFirst("X-Webhook-Signature");
                })
                .andRespond(withSuccess("ok", MediaType.TEXT_PLAIN));

        DeliveryResult result = sender.send(delivery(URL, null));

        server.verify();
        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(result.responseSnippet()).isEqualTo("ok");
        assertThat(result.error()).isNull();
        assertThat(new WebhookVerifier(clock).verify(seen[0], seen[1], PAYLOAD, List.of("whsec_current"))).isTrue();
    }

    @Test
    void rotatedSecretProducesTwoSignatures() {
        String[] signature = new String[1];
        server.expect(requestTo(URL))
                .andExpect(request -> signature[0] = request.getHeaders().getFirst("X-Webhook-Signature"))
                .andRespond(withSuccess());

        sender.send(delivery(URL, "whsec_old"));

        assertThat(signature[0].split(",")).hasSize(2);
        assertThat(new WebhookVerifier(clock).verify(String.valueOf(NOW.getEpochSecond()), signature[0], PAYLOAD,
                List.of("whsec_old"))).isTrue();
    }

    @Test
    void serverErrorIsAResultNotAnException() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).body("down"));

        DeliveryResult result = sender.send(delivery(URL, null));

        assertThat(result.statusCode()).isEqualTo(503);
        assertThat(result.responseSnippet()).isEqualTo("down");
        assertThat(ResponseClassifier.classify(result, 2, 8)).isEqualTo(Outcome.RETRY);
    }

    @Test
    void clientErrorIsAResultAndDeadLetters() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        DeliveryResult result = sender.send(delivery(URL, null));

        assertThat(result.statusCode()).isEqualTo(400);
        assertThat(ResponseClassifier.classify(result, 1, 8)).isEqualTo(Outcome.DEAD_LETTER);
    }

    @Test
    void tooManyRequestsCarriesRetryAfter() {
        server.expect(requestTo(URL))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "120"));

        DeliveryResult result = sender.send(delivery(URL, null));

        assertThat(result.statusCode()).isEqualTo(429);
        assertThat(result.retryAfterSeconds()).isEqualTo(120L);
    }

    @Test
    void retryAfterParsingAcceptsSecondsOnly() {
        assertThat(WebhookSender.parseRetryAfter("Wed, 21 Oct 2026 07:28:00 GMT")).isNull();
        assertThat(WebhookSender.parseRetryAfter(" 30 ")).isEqualTo(30L);
        assertThat(WebhookSender.parseRetryAfter(null)).isNull();
    }

    @Test
    void redirectResponseIsReportedNotFollowed() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FOUND)
                .header("Location", "http://169.254.169.254/latest/meta-data/"));

        DeliveryResult result = sender.send(delivery(URL, null));

        server.verify();   // exactly one request was made
        assertThat(result.statusCode()).isEqualTo(302);
        assertThat(ResponseClassifier.classify(result, 1, 8)).isEqualTo(Outcome.DEAD_LETTER);
    }

    @Test
    void responseSnippetIsCappedAtOneKilobyte() {
        server.expect(requestTo(URL)).andRespond(withSuccess("x".repeat(5000), MediaType.TEXT_PLAIN));

        assertThat(sender.send(delivery(URL, null)).responseSnippet()).hasSize(1024);
    }

    @Test
    void networkFailureIsTransientStatusZero() {
        server.expect(requestTo(URL)).andRespond(withException(new IOException("Connection refused")));

        DeliveryResult result = sender.send(delivery(URL, null));

        assertThat(result.statusCode()).isZero();
        assertThat(result.error()).contains("Connection refused");
        assertThat(result.permanentFailure()).isFalse();
        assertThat(ResponseClassifier.classify(result, 1, 8)).isEqualTo(Outcome.RETRY);
    }

    @Test
    void blockedAddressIsPermanent() {
        server.expect(requestTo(URL)).andRespond(
                withException(new BlockedAddressException("Blocked address for host consumer.example.com")));

        DeliveryResult result = sender.send(delivery(URL, null));

        assertThat(result.permanentFailure()).isTrue();
        assertThat(ResponseClassifier.classify(result, 1, 8)).isEqualTo(Outcome.DEAD_LETTER);
    }

    @Test
    void plainHttpTargetIsRejectedBeforeAnyRequest() {
        DeliveryResult result = sender.send(delivery("http://consumer.example.com/hook", null));

        server.verify();   // no expectations, and no request was made
        assertThat(result.permanentFailure()).isTrue();
        assertThat(result.error()).contains("https");
    }
}
