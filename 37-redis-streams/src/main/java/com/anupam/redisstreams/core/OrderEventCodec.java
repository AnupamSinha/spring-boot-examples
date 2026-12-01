package com.anupam.redisstreams.core;

import com.anupam.redisstreams.model.OrderEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Converts between {@link OrderEvent} and stream fields ({@code orderId}, {@code eventType},
 * {@code payload}, {@code createdAt}).
 *
 * @author Anupam
 */
public class OrderEventCodec {

    private final ObjectMapper objectMapper;

    /**
     * Creates the codec.
     *
     * @param objectMapper mapper able to handle {@code Instant} and {@code BigDecimal}
     */
    public OrderEventCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Encodes an event into stream fields.
     *
     * @param event the event
     * @return field/value pairs
     */
    public Map<String, String> encode(OrderEvent event) {
        try {
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put("orderId", event.orderId());
            fields.put("eventType", "OrderCreated");
            fields.put("payload", objectMapper.writeValueAsString(event));
            fields.put("createdAt", String.valueOf(event.createdAt()));
            return fields;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot serialize OrderEvent", e);
        }
    }

    /**
     * Decodes the {@code payload} field of an entry.
     *
     * @param entry the entry
     * @return the event
     * @throws MalformedEventException if the payload is missing or not valid JSON for {@link OrderEvent}
     */
    public OrderEvent decode(StreamEntry entry) {
        String payload = entry.fields().get("payload");
        if (payload == null) {
            throw new MalformedEventException("Entry " + entry.id() + " has no payload field", null);
        }
        OrderEvent event;
        try {
            event = objectMapper.readValue(payload, OrderEvent.class);
        } catch (JsonProcessingException e) {
            throw new MalformedEventException("Entry " + entry.id() + " has an invalid payload", e);
        }
        if (event == null || event.orderId() == null || event.orderId().isBlank()) {
            throw new MalformedEventException("Entry " + entry.id() + " has no orderId", null);
        }
        return event;
    }
}
