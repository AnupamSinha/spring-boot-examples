package com.anupam.taskqueue.core;

import java.time.Instant;

/**
 * A task handed to a worker, together with the lease the broker granted.
 *
 * @param task     the task
 * @param attempts how many times this task has been claimed, including this claim.
 *                 A claim that never finishes (crash, hang) still counts.
 * @param deadline when the broker will return the task to its ready queue if it is not acknowledged
 * @author Anupam
 */
public record ClaimedTask(Task task, int attempts, Instant deadline) {
}
