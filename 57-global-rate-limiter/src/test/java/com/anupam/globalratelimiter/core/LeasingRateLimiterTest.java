package com.anupam.globalratelimiter.core;

import com.anupam.globalratelimiter.memory.InMemoryCentralBucket;
import com.anupam.globalratelimiter.memory.InMemoryLeaseStore;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Lease renewal, TTL, the single-renewal lock and the over-limit bound, all without Redis.
 *
 * @author Anupam
 */
class LeasingRateLimiterTest {

    private static final String TAG = "key:test";
    private static final Executor DIRECT = Runnable::run;

    private final MutableClock clock = new MutableClock(1_000_000L);

    /** Counts central calls and can be switched to fail. */
    private static final class CountingCentral implements CentralBucket {
        final CentralBucket delegate;
        final AtomicInteger calls = new AtomicInteger();
        volatile boolean failing;

        CountingCentral(CentralBucket delegate) {
            this.delegate = delegate;
        }

        @Override
        public Grant take(String bucketKey, long capacity, double ratePerSec, long requested) {
            calls.incrementAndGet();
            if (failing) {
                throw new IllegalStateException("central down");
            }
            return delegate.take(bucketKey, capacity, ratePerSec, requested);
        }
    }

    private static LimitConfig cfg(long capacity, double rate, long lease, long lowWater, long ttlMs) {
        return new LimitConfig("p", capacity, rate, lease, lowWater, ttlMs);
    }

    @Test
    void firstRequestOnColdKeyIsAllowedByInlineRenewal() {
        InMemoryLeaseStore store = new InMemoryLeaseStore(clock);
        CountingCentral central = new CountingCentral(new InMemoryCentralBucket(clock));
        LeasingRateLimiter limiter = new LeasingRateLimiter(store, central, DIRECT);

        Decision d = limiter.check(TAG, cfg(100, 10, 10, 2, 5_000));

        assertThat(d.allowed()).isTrue();
        assertThat(d.remaining()).isEqualTo(9);
        assertThat(central.calls).hasValue(1);
    }

    @Test
    void localRequestsDoNotTouchCentralUntilLowWater() {
        InMemoryLeaseStore store = new InMemoryLeaseStore(clock);
        CountingCentral central = new CountingCentral(new InMemoryCentralBucket(clock));
        LeasingRateLimiter limiter = new LeasingRateLimiter(store, central, DIRECT);
        LimitConfig cfg = cfg(1000, 100, 10, 2, 60_000);

        // Lease of 10: the first request renews (inline) and leaves 9; seven requests leave 3.
        for (int i = 0; i < 7; i++) {
            assertThat(limiter.check(TAG, cfg).allowed()).isTrue();
        }
        assertThat(central.calls).hasValue(1);

        // Balance is now 3 -> next spend leaves 2 (== lowWater) and triggers a renewal.
        assertThat(limiter.check(TAG, cfg).allowed()).isTrue();
        assertThat(central.calls).hasValue(2);
    }

    @Test
    void deniesWhenCentralBucketIsEmptyAndReportsRetryAfter() {
        InMemoryLeaseStore store = new InMemoryLeaseStore(clock);
        CountingCentral central = new CountingCentral(new InMemoryCentralBucket(clock));
        LeasingRateLimiter limiter = new LeasingRateLimiter(store, central, DIRECT, 1);
        LimitConfig cfg = cfg(4, 0.5, 2, 0, 60_000);

        int allowed = 0;
        Decision last = null;
        for (int i = 0; i < 10; i++) {
            clock.advance(5); // lets the 1 ms renewal lock expire between calls
            last = limiter.check(TAG, cfg);
            if (last.allowed()) {
                allowed++;
            }
        }
        assertThat(allowed).isEqualTo(4); // capacity 4, rate 0.5/s, almost no time passed
        assertThat(last.allowed()).isFalse();
        assertThat(last.retryAfterSeconds()).isGreaterThanOrEqualTo(1);
        assertThat(limiter.isCentralFailing()).isFalse();
    }

    @Test
    void partialGrantIsCreditedAsIs() {
        InMemoryLeaseStore store = new InMemoryLeaseStore(clock);
        InMemoryCentralBucket bucket = new InMemoryCentralBucket(clock);
        LeasingRateLimiter limiter = new LeasingRateLimiter(store, new CountingCentral(bucket), DIRECT);
        LimitConfig cfg = cfg(3, 1, 10, 0, 60_000);

        Decision d = limiter.check(TAG, cfg); // asks for 10, central has 3
        assertThat(d.allowed()).isTrue();
        assertThat(store.balance(KeyNames.lease(TAG, "p"))).isEqualTo(2);
    }

    @Test
    void unspentLeaseExpiresAfterTtl() {
        InMemoryLeaseStore store = new InMemoryLeaseStore(clock);
        LeasingRateLimiter limiter = new LeasingRateLimiter(store,
                new CountingCentral(new InMemoryCentralBucket(clock)), DIRECT);
        LimitConfig cfg = cfg(1000, 1, 10, 0, 1_000);

        limiter.check(TAG, cfg);
        assertThat(store.balance(KeyNames.lease(TAG, "p"))).isEqualTo(9);
        clock.advance(1_001);
        assertThat(store.balance(KeyNames.lease(TAG, "p"))).isZero();
    }

    @Test
    void onlyOneBackgroundRenewalRunsAtATime() {
        InMemoryLeaseStore store = new InMemoryLeaseStore(clock);
        CountingCentral central = new CountingCentral(new InMemoryCentralBucket(clock));
        Queue<Runnable> queued = new ArrayDeque<>();
        LeasingRateLimiter limiter = new LeasingRateLimiter(store, central, queued::add, 10_000);
        LimitConfig cfg = cfg(1000, 100, 10, 8, 60_000);

        store.credit(KeyNames.lease(TAG, "p"), 9, 60_000); // below the water mark after one spend
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.check(TAG, cfg).allowed()).isTrue();
        }
        assertThat(queued).hasSize(1); // the lock stopped four more renewals
        assertThat(central.calls).hasValue(0);

        queued.poll().run();
        assertThat(central.calls).hasValue(1);
        assertThat(store.balance(KeyNames.lease(TAG, "p"))).isEqualTo(4 + 10);
    }

    @Test
    void failedBackgroundRenewalLeavesBalanceUsableAndDoesNotThrow() {
        InMemoryLeaseStore store = new InMemoryLeaseStore(clock);
        CountingCentral central = new CountingCentral(new InMemoryCentralBucket(clock));
        central.failing = true;
        LeasingRateLimiter limiter = new LeasingRateLimiter(store, central, DIRECT);
        LimitConfig cfg = cfg(1000, 100, 10, 8, 60_000);

        store.credit(KeyNames.lease(TAG, "p"), 5, 60_000);
        Decision d = limiter.check(TAG, cfg); // spends, balance 4 <= 8, renewal fails silently
        assertThat(d.allowed()).isTrue();
        assertThat(limiter.isCentralFailing()).isTrue();
        assertThat(limiter.check(TAG, cfg).allowed()).isTrue();
    }

    @Test
    void emptyLeaseWithCentralDownThrowsUnavailable() {
        InMemoryLeaseStore store = new InMemoryLeaseStore(clock);
        CountingCentral central = new CountingCentral(new InMemoryCentralBucket(clock));
        central.failing = true;
        LeasingRateLimiter limiter = new LeasingRateLimiter(store, central, DIRECT);

        assertThatThrownBy(() -> limiter.check(TAG, cfg(10, 1, 5, 1, 1_000)))
                .isInstanceOf(LimiterUnavailableException.class);
    }

    @Test
    void failedRenewalKeepsLockSoCentralIsNotHammered() {
        InMemoryLeaseStore store = new InMemoryLeaseStore(clock);
        CountingCentral central = new CountingCentral(new InMemoryCentralBucket(clock));
        central.failing = true;
        LeasingRateLimiter limiter = new LeasingRateLimiter(store, central, DIRECT, 500);
        LimitConfig cfg = cfg(10, 1, 5, 1, 1_000);

        for (int i = 0; i < 20; i++) {
            assertThatThrownBy(() -> limiter.check(TAG, cfg)).isInstanceOf(LimiterUnavailableException.class);
        }
        assertThat(central.calls).hasValue(1);
        clock.advance(501);
        assertThatThrownBy(() -> limiter.check(TAG, cfg)).isInstanceOf(LimiterUnavailableException.class);
        assertThat(central.calls).hasValue(2);
    }

    @Test
    void recoversWhenCentralComesBack() {
        InMemoryLeaseStore store = new InMemoryLeaseStore(clock);
        CountingCentral central = new CountingCentral(new InMemoryCentralBucket(clock));
        central.failing = true;
        LeasingRateLimiter limiter = new LeasingRateLimiter(store, central, DIRECT, 500);
        LimitConfig cfg = cfg(10, 1, 5, 1, 1_000);

        assertThatThrownBy(() -> limiter.check(TAG, cfg)).isInstanceOf(LimiterUnavailableException.class);
        central.failing = false;
        clock.advance(501);
        assertThat(limiter.check(TAG, cfg).allowed()).isTrue();
        assertThat(limiter.isCentralFailing()).isFalse();
    }

    /**
     * Three POPs (separate lease stores) share one central bucket. Random traffic is spread over
     * them with a fake clock. Checks: each POP never holds more than lowWater + leaseSize, the
     * whole run never admits more than capacity + rate * elapsed, and a window that starts with the
     * leases already held admits at most heldAtStart + capacity + rate * W (the documented bound).
     */
    @Test
    void admittedTrafficStaysWithinDocumentedBound() {
        int pops = 3;
        long capacity = 50;
        double rate = 20;
        LimitConfig cfg = cfg(capacity, rate, 10, 3, 1_000);
        String leaseKey = KeyNames.lease(TAG, "p");

        InMemoryCentralBucket central = new InMemoryCentralBucket(clock);
        List<InMemoryLeaseStore> stores = new ArrayList<>();
        List<LeasingRateLimiter> limiters = new ArrayList<>();
        for (int i = 0; i < pops; i++) {
            InMemoryLeaseStore s = new InMemoryLeaseStore(clock);
            stores.add(s);
            limiters.add(new LeasingRateLimiter(s, central, DIRECT, 1));
        }

        Random random = new Random(42);
        long start = clock.millis();
        long windowStartAllowed = -1;
        long heldAtWindowStart = -1;
        long windowStartMs = -1;
        long allowed = 0;

        for (int step = 0; step < 5_000; step++) {
            clock.advance(2);
            if (step == 2_000) {
                windowStartAllowed = allowed;
                heldAtWindowStart = stores.stream().mapToLong(s -> s.balance(leaseKey)).sum();
                windowStartMs = clock.millis();
            }
            int burst = random.nextInt(4); // 0..3 requests per step, so demand exceeds the 20/s rate
            for (int b = 0; b < burst; b++) {
                int pop = random.nextInt(pops);
                if (limiters.get(pop).check(TAG, cfg).allowed()) {
                    allowed++;
                }
                for (InMemoryLeaseStore s : stores) {
                    assertThat(s.balance(leaseKey)).isLessThanOrEqualTo(cfg.maxHeldPerPop());
                }
            }
        }

        double elapsedSec = (clock.millis() - start) / 1000.0;
        assertThat((double) allowed).isLessThanOrEqualTo(capacity + rate * elapsedSec);

        double windowSec = (clock.millis() - windowStartMs) / 1000.0;
        long admittedInWindow = allowed - windowStartAllowed;
        assertThat(heldAtWindowStart).isLessThanOrEqualTo(pops * cfg.maxHeldPerPop());
        assertThat((double) admittedInWindow)
                .isLessThanOrEqualTo(heldAtWindowStart + capacity + rate * windowSec);
        assertThat(allowed).isPositive();
    }
}
