package com.anupam.listennotify.listen;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Parses and validates the NOTIFY payload produced by the trigger: {@code {"id":42}}.
 *
 * @author Anupam
 */
public final class NotificationPayload {

    /** PostgreSQL rejects payloads of 8000 bytes or more, so anything longer is not ours. */
    static final int MAX_LENGTH = 8000;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private NotificationPayload() {
    }

    /**
     * Extracts the row id.
     *
     * @param payload raw payload string
     * @return the row id, always positive
     * @throws InvalidPayloadException if the payload is null, blank, too long, not a JSON object,
     *                                 or has no positive integer {@code id}
     */
    public static long parseId(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new InvalidPayloadException("Payload is empty");
        }
        if (payload.length() >= MAX_LENGTH) {
            throw new InvalidPayloadException("Payload is longer than the PostgreSQL limit");
        }
        JsonNode node;
        try {
            node = MAPPER.readTree(payload);
        } catch (JsonProcessingException e) {
            throw new InvalidPayloadException("Payload is not valid JSON");
        }
        if (node == null || !node.isObject()) {
            throw new InvalidPayloadException("Payload is not a JSON object");
        }
        JsonNode id = node.get("id");
        if (id == null || !id.isIntegralNumber() || !id.canConvertToLong()) {
            throw new InvalidPayloadException("Payload has no integer 'id'");
        }
        long value = id.asLong();
        if (value <= 0) {
            throw new InvalidPayloadException("Payload id must be positive");
        }
        return value;
    }
}
