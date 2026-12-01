package com.anupam.taskqueue.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.DoubleSupplier;

/**
 * Claims one task and decides what happens after the handler runs: acknowledge, schedule a retry
 * with backoff, or dead-letter. It runs on the caller's thread; {@link TaskWorkerPool} adds
 * concurrency.
 *
 * @author Anupam
 */
public class TaskWorker {

    private static final Logger log = LoggerFactory.getLogger(TaskWorker.class);

    /** What {@link #process} did with a task. */
    public enum Outcome {
        /** Handler succeeded and the task was acknowledged. */
        COMPLETED,
        /** Handler failed; the task waits in the delayed set for its next try. */
        RETRY_SCHEDULED,
        /** The task went to the dead-letter queue. */
        DEAD_LETTERED,
        /** Left leased (interrupted, or the broker call failed); the reaper will reclaim it. */
        ABANDONED
    }

    private final TaskBroker broker;
    private final TaskRegistry registry;
    private final RetryPolicy retryPolicy;
    private final Clock clock;
    private final Duration visibilityTimeout;
    private final DoubleSupplier random;

    /**
     * Creates the worker.
     *
     * @param broker            task storage
     * @param registry          handlers
     * @param retryPolicy       backoff schedule
     * @param clock             time source for retry times
     * @param visibilityTimeout lease length, must exceed the slowest handler
     * @param random            jitter source in [0, 1)
     */
    public TaskWorker(TaskBroker broker, TaskRegistry registry, RetryPolicy retryPolicy, Clock clock,
                      Duration visibilityTimeout, DoubleSupplier random) {
        this.broker = broker;
        this.registry = registry;
        this.retryPolicy = retryPolicy;
        this.clock = clock;
        this.visibilityTimeout = visibilityTimeout;
        this.random = random;
    }

    /**
     * Leases the next task without running it.
     *
     * @return the task, or empty if nothing is ready
     */
    public Optional<ClaimedTask> claim() {
        return broker.claim(visibilityTimeout);
    }

    /**
     * Claims and processes one task.
     *
     * @return the outcome, or empty if nothing was ready
     */
    public Optional<Outcome> pollOnce() {
        return claim().map(this::process);
    }

    /**
     * Runs the handler for a claimed task and ends the lease.
     *
     * @param claimed the claimed task
     * @return what happened
     */
    public Outcome process(ClaimedTask claimed) {
        Task task = claimed.task();
        int attempts = claimed.attempts();
        try {
            if (attempts > task.maxAttempts()) {
                return deadLetter(task, attempts, "Delivery limit exceeded: claimed " + attempts
                        + " times (worker crash or visibility timeout) with maxAttempts " + task.maxAttempts());
            }
            if (!registry.isRegistered(task.type())) {
                return deadLetter(task, attempts, "Unknown task type: " + task.type());
            }
            TaskContext context = new TaskContext(task.id(), task.type(), attempts, task.maxAttempts(),
                    task.idempotencyKey());
            try {
                registry.execute(task, context);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Task {} interrupted; leaving it for the reaper", task.id());
                return Outcome.ABANDONED;
            } catch (PermanentFailureException e) {
                return deadLetter(task, attempts, "Permanent failure: " + e.getMessage());
            } catch (Exception e) {
                return failed(task, attempts, e);
            }
            if (!broker.ack(task.id())) {
                log.warn("Task {} finished but its lease was already gone; it may run again", task.id());
                return Outcome.ABANDONED;
            }
            log.info("Completed task {} type={} attempt={}", task.id(), task.type(), attempts);
            return Outcome.COMPLETED;
        } catch (RuntimeException e) {
            log.error("Broker error while finishing task {}; the reaper will reclaim it", task.id(), e);
            return Outcome.ABANDONED;
        }
    }

    private Outcome failed(Task task, int attempts, Exception e) {
        if (attempts >= task.maxAttempts()) {
            return deadLetter(task, attempts, "Retries exhausted after " + attempts + " attempts: "
                    + describe(e));
        }
        Duration delay = retryPolicy.delayAfterAttempt(attempts, random);
        Instant runAt = clock.instant().plus(delay);
        log.warn("Task {} type={} failed on attempt {}/{}: {}. Retrying in {} ms", task.id(), task.type(),
                attempts, task.maxAttempts(), describe(e), delay.toMillis());
        return broker.retryLater(task.id(), runAt) ? Outcome.RETRY_SCHEDULED : Outcome.ABANDONED;
    }

    private Outcome deadLetter(Task task, int attempts, String reason) {
        log.error("Dead-lettering task {} type={}: {}", task.id(), task.type(), reason);
        return broker.deadLetter(task, attempts, reason) ? Outcome.DEAD_LETTERED : Outcome.ABANDONED;
    }

    private static String describe(Exception e) {
        return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
    }
}
