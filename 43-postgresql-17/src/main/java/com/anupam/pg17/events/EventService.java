package com.anupam.pg17.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Validates incoming JSON before it is stored, and exposes the {@code JSON_TABLE} queries.
 *
 * @author Anupam
 */
@Service
public class EventService {

    /** Largest accepted document, in characters. */
    static final int MAX_JSON_CHARS = 100_000;

    private final EventRepository repository;
    private final ObjectMapper mapper;

    /**
     * Creates the service.
     *
     * @param repository event persistence
     * @param mapper     JSON parser used for validation
     */
    public EventService(EventRepository repository, ObjectMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    /**
     * Stores an event after checking that it is a JSON object.
     *
     * @param json event document
     * @return id of the stored row
     * @throws IllegalArgumentException if the text is blank, too large, invalid JSON, or not an object
     */
    public long record(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("event body must not be empty");
        }
        if (json.length() > MAX_JSON_CHARS) {
            throw new IllegalArgumentException("event body is larger than " + MAX_JSON_CHARS + " characters");
        }
        JsonNode node;
        try {
            node = mapper.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("event body is not valid JSON");
        }
        if (node == null || !node.isObject()) {
            throw new IllegalArgumentException("event body must be a JSON object");
        }
        return repository.insert(json);
    }

    /**
     * Flattens event items.
     *
     * @return one row per item
     */
    public List<OrderItemRow> items() {
        return repository.findOrderItems();
    }

    /**
     * Extracts top-level event fields.
     *
     * @return one row per event
     */
    public List<EventSummary> summaries() {
        return repository.findSummaries();
    }
}
