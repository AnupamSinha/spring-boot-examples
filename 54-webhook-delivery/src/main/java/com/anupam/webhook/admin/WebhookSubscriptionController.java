package com.anupam.webhook.admin;

import com.anupam.webhook.security.UrlValidator;
import com.anupam.webhook.security.WebhookSecrets;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Creates subscriptions and rotates secrets. Add authentication before exposing it. */
@RestController
@RequestMapping("/admin/webhooks")
public class WebhookSubscriptionController {

    private final JdbcClient jdbc;
    private final UrlValidator urlValidator;

    /** Request body for a new subscription. */
    public record SubscribeRequest(String eventType, String targetUrl) {
    }

    /** Subscription id and the secret, which is shown only once. */
    public record SubscribeResponse(long id, String secret) {
    }

    /** Creates the controller. */
    public WebhookSubscriptionController(JdbcClient jdbc, UrlValidator urlValidator) {
        this.jdbc = jdbc;
        this.urlValidator = urlValidator;
    }

    /** Validates the URL (scheme, userinfo, every resolved address), then stores the subscription. */
    @PostMapping("/subscribe")
    public SubscribeResponse subscribe(@RequestBody SubscribeRequest request) {
        if (request.eventType() == null || request.eventType().isBlank()) {
            throw new IllegalArgumentException("eventType is required");
        }
        urlValidator.validate(request.targetUrl());
        String secret = WebhookSecrets.newSecret();
        long id = jdbc.sql("""
                INSERT INTO webhook_subscriptions (event_type, target_url, secret)
                VALUES (:eventType, :targetUrl, :secret)
                RETURNING id
                """)
            .param("eventType", request.eventType())
            .param("targetUrl", request.targetUrl().trim())
            .param("secret", secret)   // encrypt before storing in a real system
            .query(Long.class)
            .single();
        return new SubscribeResponse(id, secret);
    }

    /** Rotates the secret; the old one is still signed for 24 hours. */
    @PostMapping("/subscriptions/{id}/rotate-secret")
    public ResponseEntity<SubscribeResponse> rotate(@PathVariable long id) {
        String newSecret = WebhookSecrets.newSecret();
        int updated = jdbc.sql("""
                UPDATE webhook_subscriptions
                SET previous_secret            = secret,
                    previous_secret_expires_at = NOW() + INTERVAL '24 hours',
                    secret                     = :newSecret
                WHERE id = :id
                """)
            .param("newSecret", newSecret)
            .param("id", id)
            .update();
        return updated == 1 ? ResponseEntity.ok(new SubscribeResponse(id, newSecret))
                : ResponseEntity.notFound().build();
    }
}
