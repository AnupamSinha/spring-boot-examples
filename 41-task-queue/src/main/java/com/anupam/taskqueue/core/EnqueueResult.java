package com.anupam.taskqueue.core;

/**
 * Outcome of an enqueue call.
 *
 * @param taskId    id of the new task, or of the existing task when {@code duplicate} is true
 * @param duplicate true if the idempotency key was already seen and nothing was enqueued
 * @author Anupam
 */
public record EnqueueResult(String taskId, boolean duplicate) {
}
