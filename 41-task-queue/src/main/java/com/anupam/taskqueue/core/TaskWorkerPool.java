package com.anupam.taskqueue.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs tasks on virtual threads, at most {@code concurrency} at a time. One dispatcher thread
 * takes a permit first and claims a task second, so a task is never leased unless a worker slot is
 * free to run it (a lease that waits for a slot would burn its visibility timeout).
 *
 * @author Anupam
 */
public class TaskWorkerPool {

    private static final Logger log = LoggerFactory.getLogger(TaskWorkerPool.class);

    private final TaskWorker worker;
    private final int concurrency;
    private final Duration pollInterval;
    private final Semaphore permits;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private ExecutorService executor;
    private Thread dispatcher;

    /**
     * Creates the pool. Nothing runs until {@link #start()}.
     *
     * @param worker       claims and processes tasks
     * @param concurrency  maximum tasks running at once
     * @param pollInterval wait between claim attempts when no task is ready
     */
    public TaskWorkerPool(TaskWorker worker, int concurrency, Duration pollInterval) {
        if (concurrency < 1) {
            throw new IllegalArgumentException("concurrency must be >= 1");
        }
        this.worker = worker;
        this.concurrency = concurrency;
        this.pollInterval = pollInterval;
        this.permits = new Semaphore(concurrency);
    }

    /**
     * Starts the dispatcher. Calling it twice has no effect.
     */
    public synchronized void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        executor = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("task-worker-", 0).factory());
        dispatcher = Thread.ofVirtual().name("task-dispatcher").start(this::dispatchLoop);
        log.info("Task worker pool started with concurrency {}", concurrency);
    }

    /**
     * Number of tasks running right now.
     *
     * @return in-flight task count
     */
    public int inFlight() {
        return concurrency - permits.availablePermits();
    }

    /**
     * Stops claiming, then waits for running tasks to finish. Tasks still running when the timeout
     * passes are interrupted and stay leased; the reaper returns them to the queue after their
     * visibility timeout. Tasks that were never claimed stay in their ready queues.
     *
     * @param timeout how long to wait for running tasks
     * @return true if every running task finished in time
     */
    public boolean stop(Duration timeout) {
        ExecutorService exec;
        Thread disp;
        synchronized (this) {
            if (!running.compareAndSet(true, false)) {
                return true;
            }
            exec = executor;
            disp = dispatcher;
        }
        long deadline = System.nanoTime() + timeout.toNanos();
        try {
            disp.join(Math.max(1, timeout.toMillis()));
            exec.shutdown();
            boolean done = exec.awaitTermination(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            if (!done) {
                log.warn("{} task(s) still running after {}; interrupting", inFlight(), timeout);
                exec.shutdownNow();
            }
            log.info("Task worker pool stopped");
            return done;
        } catch (InterruptedException e) {
            exec.shutdownNow();
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void dispatchLoop() {
        while (running.get()) {
            boolean acquired = false;
            try {
                // A timed wait (not an interrupt) lets stop() end the loop without
                // interrupting a claim that is already talking to Redis.
                acquired = permits.tryAcquire(pollInterval.toMillis(), TimeUnit.MILLISECONDS);
                if (!acquired) {
                    continue;
                }
                Optional<ClaimedTask> claimed = worker.claim();
                if (claimed.isEmpty()) {
                    permits.release();
                    acquired = false;
                    Thread.sleep(pollInterval.toMillis());
                    continue;
                }
                ClaimedTask task = claimed.get();
                acquired = false; // ownership of the permit moves to the worker thread
                try {
                    executor.execute(() -> {
                        try {
                            worker.process(task);
                        } finally {
                            permits.release();
                        }
                    });
                } catch (RuntimeException e) {
                    permits.release(); // not submitted; the lease expires and the reaper reclaims it
                    throw e;
                }
            } catch (InterruptedException e) {
                if (acquired) {
                    permits.release();
                }
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                if (acquired) {
                    permits.release();
                }
                log.error("Dispatcher error, retrying in {}", pollInterval, e);
                sleepQuietly();
            }
        }
    }

    private void sleepQuietly() {
        try {
            Thread.sleep(pollInterval.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
