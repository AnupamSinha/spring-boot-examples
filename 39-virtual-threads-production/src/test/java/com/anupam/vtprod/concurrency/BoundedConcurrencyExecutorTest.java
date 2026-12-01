package com.anupam.vtprod.concurrency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class BoundedConcurrencyExecutorTest {

    @Test
    void rejectsLimitBelowOne() {
        assertThatThrownBy(() -> new BoundedConcurrencyExecutor(0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void neverExceedsLimitAndReachesIt() throws Exception {
        int limit = 4;
        int tasks = 40;
        AtomicInteger running = new AtomicInteger();
        AtomicInteger observedMax = new AtomicInteger();
        CountDownLatch limitReached = new CountDownLatch(limit);
        List<Future<Integer>> futures = new ArrayList<>();

        try (BoundedConcurrencyExecutor executor = new BoundedConcurrencyExecutor(limit)) {
            for (int i = 0; i < tasks; i++) {
                futures.add(executor.submit(() -> {
                    int now = running.incrementAndGet();
                    observedMax.accumulateAndGet(now, Math::max);
                    limitReached.countDown();
                    // Hold every task until `limit` tasks run together, proving the limit is reachable.
                    limitReached.await();
                    running.decrementAndGet();
                    return now;
                }));
            }
            for (Future<Integer> f : futures) {
                f.get();
            }
            assertThat(executor.peak()).isEqualTo(limit);
            assertThat(executor.inFlight()).isZero();
            assertThat(executor.availablePermits()).isEqualTo(limit);
        }
        assertThat(observedMax.get()).isEqualTo(limit);
    }

    @Test
    void submitBlocksWhenAllPermitsAreTaken() throws Exception {
        int limit = 2;
        CountDownLatch started = new CountDownLatch(limit);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger submitted = new AtomicInteger();

        try (BoundedConcurrencyExecutor executor = new BoundedConcurrencyExecutor(limit)) {
            Thread producer = Thread.ofPlatform().start(() -> {
                try {
                    for (int i = 0; i < limit + 1; i++) {
                        executor.submit(() -> {
                            started.countDown();
                            release.await();
                            return null;
                        });
                        submitted.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });

            started.await();
            // The producer is parked in Semaphore.acquire for the third task.
            while (producer.getState() != Thread.State.WAITING) {
                Thread.onSpinWait();
            }
            assertThat(submitted.get()).isEqualTo(limit);
            assertThat(executor.inFlight()).isEqualTo(limit);
            assertThat(executor.availablePermits()).isZero();

            release.countDown();
            producer.join();
            assertThat(submitted.get()).isEqualTo(limit + 1);
        }
    }

    @Test
    void releasesPermitWhenTaskFails() throws Exception {
        try (BoundedConcurrencyExecutor executor = new BoundedConcurrencyExecutor(1)) {
            Future<Object> failing = executor.submit(() -> {
                throw new IllegalStateException("boom");
            });
            assertThatThrownBy(failing::get)
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalStateException.class);

            // Would block forever if the permit leaked.
            assertThat(executor.submit(() -> "ok").get()).isEqualTo("ok");
        }
    }
}
