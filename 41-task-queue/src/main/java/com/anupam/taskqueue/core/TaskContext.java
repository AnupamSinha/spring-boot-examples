package com.anupam.taskqueue.core;

/**
 * Metadata passed to a handler next to its payload. Because delivery is at-least-once, a handler
 * can use {@code taskId} or {@code idempotencyKey} as the key of its own duplicate check.
 *
 * @param taskId         id of the task
 * @param type           task type
 * @param attempt        delivery number, starting at 1
 * @param maxAttempts    deliveries allowed
 * @param idempotencyKey the key given at enqueue time, may be {@code null}
 * @author Anupam
 */
public record TaskContext(String taskId, String type, int attempt, int maxAttempts, String idempotencyKey) {
}
