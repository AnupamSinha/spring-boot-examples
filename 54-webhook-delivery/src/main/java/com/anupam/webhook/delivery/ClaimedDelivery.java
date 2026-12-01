package com.anupam.webhook.delivery;

import java.util.UUID;

/**
 * A delivery row claimed by a worker, joined with the subscription data needed to send it.
 * {@code attemptCount} already includes the attempt being made.
 */
public record ClaimedDelivery(
        long id,
        long subscriptionId,
        UUID eventId,
        String eventType,
        String aggregateId,
        String payload,
        int attemptCount,
        int maxAttempts,
        String targetUrl,
        String apiVersion,
        int rateLimitPerSec,
        String secret,
        String previousSecret) {
}
