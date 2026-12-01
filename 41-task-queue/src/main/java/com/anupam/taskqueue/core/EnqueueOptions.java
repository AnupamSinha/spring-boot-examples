package com.anupam.taskqueue.core;

import java.time.Duration;

/**
 * Optional settings for {@link TaskProducer#enqueue}. Any field may be {@code null}.
 *
 * @param priority       defaults to NORMAL
 * @param maxAttempts    defaults to the configured value
 * @param delay          run no earlier than now plus this delay
 * @param idempotencyKey enqueues with the same key inside the idempotency window are dropped
 * @author Anupam
 */
public record EnqueueOptions(Priority priority, Integer maxAttempts, Duration delay, String idempotencyKey) {

    /**
     * No options: all defaults.
     *
     * @return options with every field null
     */
    public static EnqueueOptions none() {
        return new EnqueueOptions(null, null, null, null);
    }
}
