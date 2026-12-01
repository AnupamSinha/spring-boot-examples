package com.anupam.taskqueue.core;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Storage and hand-off of tasks. The Redis implementation is {@code RedisTaskBroker}; tests use
 * {@code InMemoryTaskBroker}, which follows the same rules, so queue logic runs without Redis.
 *
 * <p>Life of a task: {@code enqueue} puts it in a ready queue (or the delayed set), {@code claim}
 * leases it to a worker, then exactly one of {@code ack}, {@code retryLater} or {@code deadLetter}
 * ends the lease. A lease that is never ended is undone by {@code reclaimExpired}. Delivery is
 * at-least-once: after a reclaim the same task can run again.
 *
 * @author Anupam
 */
public interface TaskBroker {

    /**
     * Stores a task. If {@code task.runAt()} is in the future the task waits in the delayed set,
     * otherwise it goes to the ready queue of its priority. If the task has an idempotency key that
     * was already used within the idempotency window, nothing is stored.
     *
     * @param task the task
     * @return the id of the stored task, or of the earlier task for a duplicate
     */
    EnqueueResult enqueue(Task task);

    /**
     * Moves every delayed task that is due to its ready queue. Atomic per task: two callers never
     * promote the same task twice.
     *
     * @return number of tasks promoted
     */
    int promoteDue();

    /**
     * Leases the next task, trying HIGH, then NORMAL, then LOW. Does not block.
     *
     * @param visibilityTimeout how long the lease lasts
     * @return the task, or empty if every ready queue is empty
     */
    Optional<ClaimedTask> claim(Duration visibilityTimeout);

    /**
     * Ends the lease and deletes the task.
     *
     * @param taskId task id
     * @return false if the task was not leased (for example the lease expired and was reclaimed)
     */
    boolean ack(String taskId);

    /**
     * Ends the lease and schedules the task to become ready again at {@code runAt}.
     *
     * @param taskId task id
     * @param runAt  when the task becomes ready
     * @return false if the task was not leased
     */
    boolean retryLater(String taskId, Instant runAt);

    /**
     * Ends the lease and moves the task to the dead-letter queue.
     *
     * @param task     the task
     * @param attempts deliveries used
     * @param reason   why the task is dead-lettered
     * @return false if the task was not leased
     */
    boolean deadLetter(Task task, int attempts, String reason);

    /**
     * Returns every task whose lease has expired to the front of its ready queue. The attempt
     * counter is kept, so a task that keeps killing its worker eventually runs out of attempts.
     *
     * @return ids of the reclaimed tasks
     */
    List<String> reclaimExpired();

    /**
     * Current queue sizes.
     *
     * @return the sizes
     */
    QueueStats stats();

    /**
     * Dead-lettered tasks, newest first.
     *
     * @param limit maximum number of entries
     * @return the entries
     */
    List<DeadLetter> deadLetters(int limit);

    /**
     * Moves a dead-lettered task back to its ready queue with a fresh attempt counter.
     *
     * @param taskId task id
     * @return false if there is no such dead letter
     */
    boolean requeueDeadLetter(String taskId);
}
