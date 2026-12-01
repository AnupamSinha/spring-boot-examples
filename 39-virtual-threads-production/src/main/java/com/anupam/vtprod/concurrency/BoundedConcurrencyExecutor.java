package com.anupam.vtprod.concurrency;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs each task on its own virtual thread while allowing at most {@code limit} tasks in flight.
 *
 * <p>{@link #submit(Callable)} blocks the calling thread until a permit is free, so a producer loop
 * cannot create more than {@code limit} unfinished virtual threads.
 *
 * @author Anupam
 */
public class BoundedConcurrencyExecutor implements AutoCloseable {

    private final Semaphore permits;
    private final int limit;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicInteger peak = new AtomicInteger();

    /**
     * Creates the executor.
     *
     * @param limit maximum number of concurrently running tasks, at least 1
     * @throws IllegalArgumentException if {@code limit} is less than 1
     */
    public BoundedConcurrencyExecutor(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be >= 1");
        }
        this.limit = limit;
        this.permits = new Semaphore(limit);
    }

    /**
     * Submits a task, waiting for a free permit first.
     *
     * @param task the task
     * @param <T>  result type
     * @return a future for the result
     * @throws InterruptedException if interrupted while waiting for a permit
     */
    public <T> Future<T> submit(Callable<T> task) throws InterruptedException {
        permits.acquire();
        try {
            return executor.submit(() -> {
                int now = inFlight.incrementAndGet();
                peak.accumulateAndGet(now, Math::max);
                try {
                    return task.call();
                } finally {
                    inFlight.decrementAndGet();
                    permits.release();
                }
            });
        } catch (RejectedExecutionException | NullPointerException e) {
            permits.release();
            throw e;
        }
    }

    /**
     * Returns the configured limit.
     *
     * @return the maximum concurrency
     */
    public int limit() {
        return limit;
    }

    /**
     * Returns the number of tasks currently running.
     *
     * @return tasks in flight
     */
    public int inFlight() {
        return inFlight.get();
    }

    /**
     * Returns the highest number of tasks that ran at the same time.
     *
     * @return the observed peak
     */
    public int peak() {
        return peak.get();
    }

    /**
     * Returns the number of currently free permits.
     *
     * @return available permits
     */
    public int availablePermits() {
        return permits.availablePermits();
    }

    /**
     * Waits for running tasks and shuts down the executor.
     */
    @Override
    public void close() {
        executor.close();
    }
}
