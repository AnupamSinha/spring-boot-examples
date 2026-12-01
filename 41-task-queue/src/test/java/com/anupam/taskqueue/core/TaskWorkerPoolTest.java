package com.anupam.taskqueue.core;

import com.anupam.taskqueue.memory.InMemoryTaskBroker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the real pool on virtual threads against the in-memory broker. Uses the system clock; waits
 * are latches with timeouts, not fixed sleeps.
 */
class TaskWorkerPoolTest {

    record Job(int n) { }

    /** Handler with a hook the test controls. */
    static class HookHandler implements TaskHandler<Job> {
        final Map<Integer, AtomicInteger> runs = new ConcurrentHashMap<>();
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger maxRunning = new AtomicInteger();
        volatile CountDownLatch started = new CountDownLatch(0);
        volatile CountDownLatch release = new CountDownLatch(1);
        volatile CountDownLatch done = new CountDownLatch(0);

        @Override
        public String type() {
            return "job";
        }

        @Override
        public Class<Job> payloadType() {
            return Job.class;
        }

        @Override
        public void handle(Job payload, TaskContext context) throws Exception {
            int now = running.incrementAndGet();
            maxRunning.accumulateAndGet(now, Math::max);
            try {
                started.countDown();
                assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                runs.computeIfAbsent(payload.n(), k -> new AtomicInteger()).incrementAndGet();
            } finally {
                running.decrementAndGet();
                done.countDown();
            }
        }
    }

    private final Clock clock = Clock.systemUTC();
    private final InMemoryTaskBroker broker = new InMemoryTaskBroker(clock, Duration.ofHours(1));
    private final HookHandler handler = new HookHandler();
    private final TaskCodec codec = new TaskCodec();
    private final TaskRegistry registry = new TaskRegistry(List.of(handler), codec);
    private final TaskProducer producer = new TaskProducer(broker, registry, codec, clock, 3);
    private final TaskWorker worker = new TaskWorker(broker, registry,
            new RetryPolicy(Duration.ofMillis(10), Duration.ofMillis(100), 0), clock, Duration.ofMinutes(1), () -> 0);
    private TaskWorkerPool pool;

    @AfterEach
    void tearDown() {
        if (pool != null) {
            pool.stop(Duration.ofSeconds(5));
        }
    }

    private void enqueue(int n) {
        producer.enqueue("job", new Job(n), EnqueueOptions.none());
    }

    @Test
    void concurrentWorkersProcessEveryTaskExactlyOnceWhenNothingFails() throws Exception {
        int tasks = 300;
        handler.release.countDown();
        handler.done = new CountDownLatch(tasks);
        for (int i = 0; i < tasks; i++) {
            enqueue(i);
        }
        pool = new TaskWorkerPool(worker, 16, Duration.ofMillis(5));
        pool.start();

        assertThat(handler.done.await(20, TimeUnit.SECONDS)).isTrue();

        assertThat(handler.runs).hasSize(tasks);
        assertThat(handler.runs.values()).allSatisfy(count -> assertThat(count.get()).isEqualTo(1));
        pool.stop(Duration.ofSeconds(5));
        assertThat(broker.stats()).isEqualTo(new QueueStats(0, 0, 0, 0, 0, 0));
    }

    @Test
    void neverRunsMoreTasksAtOnceThanTheConcurrencyLimit() throws Exception {
        handler.started = new CountDownLatch(3);
        for (int i = 0; i < 10; i++) {
            enqueue(i);
        }
        pool = new TaskWorkerPool(worker, 3, Duration.ofMillis(5));
        pool.start();

        assertThat(handler.started.await(10, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(150); // give a wrongly unbounded pool time to start more
        assertThat(handler.running.get()).isEqualTo(3);
        assertThat(pool.inFlight()).isEqualTo(3);
        assertThat(broker.stats().ready()).as("unclaimed tasks stay queued, not leased").isEqualTo(7);
        assertThat(broker.stats().processing()).isEqualTo(3);

        handler.release.countDown();
        assertThat(handler.maxRunning.get()).isEqualTo(3);
    }

    @Test
    void gracefulShutdownWaitsForInFlightTasksAndLeavesQueuedOnesUntouched() throws Exception {
        handler.started = new CountDownLatch(2);
        handler.done = new CountDownLatch(2);
        for (int i = 0; i < 5; i++) {
            enqueue(i);
        }
        pool = new TaskWorkerPool(worker, 2, Duration.ofMillis(5));
        pool.start();
        assertThat(handler.started.await(10, TimeUnit.SECONDS)).isTrue();

        ExecutorService stopper = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> stopped = stopper.submit(() -> pool.stop(Duration.ofSeconds(10)));
            Thread.sleep(200);
            assertThat(stopped.isDone()).as("stop() must wait for running tasks").isFalse();

            handler.release.countDown();

            assertThat(stopped.get(10, TimeUnit.SECONDS)).as("both tasks finished in time").isTrue();
        } finally {
            stopper.shutdownNow();
        }
        assertThat(handler.runs).hasSize(2);
        QueueStats stats = broker.stats();
        assertThat(stats.processing()).as("in-flight tasks were acknowledged").isZero();
        assertThat(stats.ready()).as("tasks never claimed stay queued").isEqualTo(3);
    }

    @Test
    void shutdownTimeoutInterruptsStuckTasksAndLeavesThemLeased() throws Exception {
        handler.started = new CountDownLatch(1);
        enqueue(1);
        pool = new TaskWorkerPool(worker, 1, Duration.ofMillis(5));
        pool.start();
        assertThat(handler.started.await(10, TimeUnit.SECONDS)).isTrue();

        boolean clean = pool.stop(Duration.ofMillis(200));

        assertThat(clean).isFalse();
        // The handler was interrupted before it finished: lease kept, so the reaper can reclaim it.
        assertThat(broker.stats().processing()).isEqualTo(1);
        assertThat(handler.runs).isEmpty();
    }

    @Test
    void stoppingAPoolThatNeverStartedIsHarmless() {
        pool = new TaskWorkerPool(worker, 1, Duration.ofMillis(5));

        assertThat(pool.stop(Duration.ofMillis(10))).isTrue();
        assertThat(pool.inFlight()).isZero();
    }
}
