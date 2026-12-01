package com.anupam.webhook.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Writes one outbox row per domain event. Call it inside the caller's transaction. */
@Component
public class OutboxPublisher {

    /** Default payload version; each subscription also carries its own api_version. */
    static final String API_VERSION = "2024-01";

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    /** Creates the publisher. */
    public OutboxPublisher(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    /**
     * Inserts the event wrapped in the standard envelope and returns its stable event id.
     * Must run inside the caller's {@code @Transactional} method so the event commits with the change.
     */
    public UUID publish(String eventType, String aggregateId, Map<String, Object> data) {
        UUID eventId = UUID.randomUUID();
        String payload;
        try {
            payload = objectMapper.writeValueAsString(buildEnvelope(eventId, eventType, Instant.now(), data));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Event data is not serializable", e);
        }
        jdbc.sql("""
                INSERT INTO outbox_events (event_id, event_type, aggregate_id, payload)
                VALUES (:eventId, :eventType, :aggregateId, CAST(:payload AS jsonb))
                """)
            .param("eventId", eventId)
            .param("eventType", eventType)
            .param("aggregateId", aggregateId)
            .param("payload", payload)
            .update();
        return eventId;
    }

    /** Builds the stable envelope: id, type, api_version, created_at, data. */
    static Map<String, Object> buildEnvelope(UUID eventId, String eventType, Instant createdAt,
                                             Map<String, Object> data) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("id", eventId.toString());
        envelope.put("type", eventType);
        envelope.put("api_version", API_VERSION);
        envelope.put("created_at", createdAt.toString());
        envelope.put("data", data);
        return envelope;
    }
}
