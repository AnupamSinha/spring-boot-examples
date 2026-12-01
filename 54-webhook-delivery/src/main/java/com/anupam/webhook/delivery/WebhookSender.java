package com.anupam.webhook.delivery;

import com.anupam.webhook.security.BlockedAddressException;
import com.anupam.webhook.security.UrlValidator;
import com.anupam.webhook.security.WebhookSigner;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Signs and POSTs a payload. Returns a result for any HTTP status and for network failures,
 * and never throws for those. Holds no database transaction.
 */
@Component
public class WebhookSender {

    private final RestClient client;
    private final WebhookSigner signer;
    private final UrlValidator urlValidator;
    private final Clock clock;

    /** Creates the sender. */
    public WebhookSender(@Qualifier("webhookRestClient") RestClient client, WebhookSigner signer,
                         UrlValidator urlValidator, Clock clock) {
        this.client = client;
        this.signer = signer;
        this.urlValidator = urlValidator;
        this.clock = clock;
    }

    /** Sends one delivery attempt. The signed string and the request body are the same bytes. */
    public DeliveryResult send(ClaimedDelivery d) {
        long start = System.nanoTime();
        URI uri;
        try {
            uri = urlValidator.validateFormat(d.targetUrl());
        } catch (IllegalArgumentException e) {
            return DeliveryResult.permanent(truncate("Invalid target URL: " + e.getMessage(), 500), elapsedMs(start));
        }
        try {
            String timestamp = String.valueOf(clock.instant().getEpochSecond());
            String signature = signer.signatureHeader(timestamp, d.payload(), d.secret(), d.previousSecret());

            return client.post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Webhook-Id", d.eventId().toString())
                    .header("X-Webhook-Event", d.eventType())
                    .header("X-Webhook-Version", d.apiVersion())
                    .header("X-Webhook-Attempt", String.valueOf(d.attemptCount()))
                    .header("X-Webhook-Timestamp", timestamp)
                    .header("X-Webhook-Signature", signature)
                    .body(d.payload().getBytes(StandardCharsets.UTF_8))
                    .exchange((request, response) -> new DeliveryResult(
                            response.getStatusCode().value(),
                            parseRetryAfter(response.getHeaders().getFirst("Retry-After")),
                            null,
                            readSnippet(response.getBody()),
                            elapsedMs(start),
                            false));
        } catch (RuntimeException e) {
            String error = truncate(e.toString(), 500);
            if (hasCause(e, BlockedAddressException.class)) {
                return DeliveryResult.permanent(error, elapsedMs(start));
            }
            return new DeliveryResult(0, null, error, null, elapsedMs(start), false);
        }
    }

    /** Parses the seconds form of Retry-After. The HTTP-date form is ignored. */
    static Long parseRetryAfter(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean hasCause(Throwable t, Class<? extends Throwable> type) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (type.isInstance(c)) {
                return true;
            }
        }
        return false;
    }

    private static String readSnippet(InputStream body) throws IOException {
        return new String(body.readNBytes(1024), StandardCharsets.UTF_8);
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
