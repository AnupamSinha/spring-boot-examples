package com.anupam.taskqueue.core;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * JSON conversion for tasks and payloads. The mapper is private to the queue and has no default
 * typing, so JSON can never select a Java class: every target class comes from code
 * ({@link Task}, {@link DeadLetter}, or a handler's {@link TaskHandler#payloadType()}).
 * Unknown properties are rejected.
 *
 * @author Anupam
 */
public class TaskCodec {

    private final ObjectMapper mapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    /**
     * Serializes a value to a JSON string.
     *
     * @param value the value
     * @return JSON text
     */
    public String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize " + value.getClass().getSimpleName(), e);
        }
    }

    /**
     * Parses a JSON string into a fixed class.
     *
     * @param json JSON text
     * @param type target class chosen by code
     * @param <T>  target type
     * @return the value
     */
    public <T> T read(String json, Class<T> type) {
        try {
            return mapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot parse " + type.getSimpleName(), e);
        }
    }

    /**
     * Converts a value (for example a payload object) to a JSON tree.
     *
     * @param value the value
     * @return the tree
     */
    public JsonNode toTree(Object value) {
        try {
            return mapper.valueToTree(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidTaskException("Payload cannot be converted to JSON", e);
        }
    }

    /**
     * Converts a JSON tree to the payload class declared by a handler.
     *
     * @param node JSON tree
     * @param type payload class from a {@link TaskHandler}
     * @param <T>  payload type
     * @return the payload
     */
    public <T> T treeToValue(JsonNode node, Class<T> type) {
        try {
            return mapper.treeToValue(node, type);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new InvalidTaskException("Payload does not match " + type.getSimpleName() + ": "
                    + e.getMessage(), e);
        }
    }
}
