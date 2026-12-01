package com.anupam.webhook.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Unit test for the event envelope. */
class OutboxEnvelopeTest {

    @Test
    void envelopeCarriesStableIdTypeVersionAndData() {
        UUID id = UUID.randomUUID();
        Map<String, Object> envelope = OutboxPublisher.buildEnvelope(id, "order.shipped",
                Instant.parse("2025-01-15T10:30:00Z"), Map.of("order_id", 1));

        assertThat(envelope).containsEntry("id", id.toString())
                .containsEntry("type", "order.shipped")
                .containsEntry("api_version", "2024-01")
                .containsEntry("created_at", "2025-01-15T10:30:00Z")
                .containsEntry("data", Map.of("order_id", 1));
    }
}
