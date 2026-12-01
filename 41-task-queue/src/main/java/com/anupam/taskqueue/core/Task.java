package com.anupam.taskqueue.core;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.Objects;

/**
 * A unit of work as stored in the broker. The {@code type} names a registered
 * {@link TaskHandler}; the {@code payload} is plain JSON that only that handler's declared
 * payload class is allowed to interpret. The attempt counter is kept by the broker, not here.
 *
 * @param id             unique task id
 * @param type           handler type name, for example {@code send-email}
 * @param payload        JSON payload
 * @param priority       queue priority
 * @param maxAttempts    total deliveries allowed, including the first
 * @param idempotencyKey optional key used to drop duplicate enqueues, may be {@code null}
 * @param enqueuedAt     when the task was submitted
 * @param runAt          earliest run time, or {@code null} for "as soon as possible"
 * @author Anupam
 */
public record Task(String id, String type, JsonNode payload, Priority priority, int maxAttempts,
                   String idempotencyKey, Instant enqueuedAt, Instant runAt) {

    /**
     * Validates required fields.
     */
    public Task {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(priority, "priority");
        Objects.requireNonNull(enqueuedAt, "enqueuedAt");
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be >= 1");
        }
    }
}
