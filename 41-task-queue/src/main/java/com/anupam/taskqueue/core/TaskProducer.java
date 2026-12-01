package com.anupam.taskqueue.core;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Submits tasks. Rejects unknown task types and payloads the handler cannot read before anything
 * is stored, so bad submissions fail at the caller instead of in a worker.
 *
 * @author Anupam
 */
public class TaskProducer {

    /** Upper bound for {@code maxAttempts}. */
    public static final int MAX_ATTEMPTS_LIMIT = 100;
    private static final int MAX_KEY_LENGTH = 200;

    private final TaskBroker broker;
    private final TaskRegistry registry;
    private final TaskCodec codec;
    private final Clock clock;
    private final int defaultMaxAttempts;

    /**
     * Creates the producer.
     *
     * @param broker             where tasks are stored
     * @param registry           known task types
     * @param codec              payload converter
     * @param clock              time source
     * @param defaultMaxAttempts attempts when the caller gives none
     */
    public TaskProducer(TaskBroker broker, TaskRegistry registry, TaskCodec codec, Clock clock,
                        int defaultMaxAttempts) {
        this.broker = broker;
        this.registry = registry;
        this.codec = codec;
        this.clock = clock;
        this.defaultMaxAttempts = defaultMaxAttempts;
    }

    /**
     * Validates and stores a task.
     *
     * @param type    registered task type
     * @param payload a {@link JsonNode} or any object Jackson can convert to the handler's payload
     * @param options optional settings
     * @return the task id and whether it was a duplicate
     * @throws UnknownTaskTypeException if the type is not registered
     * @throws InvalidTaskException     if the payload or an option is invalid
     */
    public EnqueueResult enqueue(String type, Object payload, EnqueueOptions options) {
        if (type == null || type.isBlank()) {
            throw new InvalidTaskException("Task type is required");
        }
        if (payload == null) {
            throw new InvalidTaskException("Payload is required");
        }
        EnqueueOptions opts = options == null ? EnqueueOptions.none() : options;
        JsonNode tree = codec.toTree(payload);
        if (tree.isNull()) {
            throw new InvalidTaskException("Payload is required");
        }
        registry.validate(type, tree);

        int maxAttempts = opts.maxAttempts() == null ? defaultMaxAttempts : opts.maxAttempts();
        if (maxAttempts < 1 || maxAttempts > MAX_ATTEMPTS_LIMIT) {
            throw new InvalidTaskException("maxAttempts must be between 1 and " + MAX_ATTEMPTS_LIMIT);
        }
        Duration delay = opts.delay();
        if (delay != null && delay.isNegative()) {
            throw new InvalidTaskException("delay must not be negative");
        }
        String key = opts.idempotencyKey();
        if (key != null && (key.isBlank() || key.length() > MAX_KEY_LENGTH)) {
            throw new InvalidTaskException("idempotencyKey must be 1-" + MAX_KEY_LENGTH + " characters");
        }

        Instant now = clock.instant();
        Instant runAt = delay == null || delay.isZero() ? null : now.plus(delay);
        Priority priority = opts.priority() == null ? Priority.NORMAL : opts.priority();
        Task task = new Task(UUID.randomUUID().toString(), type, tree, priority, maxAttempts, key, now, runAt);
        return broker.enqueue(task);
    }
}
