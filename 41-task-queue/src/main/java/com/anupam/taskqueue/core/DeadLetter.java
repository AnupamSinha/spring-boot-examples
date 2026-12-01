package com.anupam.taskqueue.core;

import java.time.Instant;

/**
 * A task that will not be retried automatically.
 *
 * @param task     the task
 * @param attempts deliveries used before the task was dead-lettered
 * @param reason   why it was dead-lettered
 * @param failedAt when it was dead-lettered
 * @author Anupam
 */
public record DeadLetter(Task task, int attempts, String reason, Instant failedAt) {
}
