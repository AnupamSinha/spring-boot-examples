package com.anupam.globalratelimiter.core;

import com.anupam.globalratelimiter.memory.InMemoryCentralBucket;
import com.anupam.globalratelimiter.memory.InMemoryLeaseStore;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fail-open, fail-closed and local-share behaviour when the limiter cannot answer.
 *
 * @author Anupam
 */
class GuardedRateLimiterTest {

    private static final String TAG = "key:test";
    private final MutableClock clock = new MutableClock(1_000_000L);
    private final LimitConfig cfg = new LimitConfig("p", 10, 5, 5, 1, 1_000);

    private GuardedRateLimiter guardWithCentralDown(int popCount) {
        CentralBucket down = (key, cap, rate, req) -> {
            throw new IllegalStateException("central down");
        };
        LeasingRateLimiter limiter = new LeasingRateLimiter(new InMemoryLeaseStore(clock), down, Runnable::run);
        return new GuardedRateLimiter(limiter, clock, popCount);
    }

    @Test
    void failOpenAllowsAndMarksFallback() {
        GuardedRateLimiter guard = guardWithCentralDown(2);
        Decision d = guard.check(TAG, cfg, FailMode.OPEN);
        assertThat(d.allowed()).isTrue();
        assertThat(d.fallback()).isTrue();
        assertThat(guard.fallbackCount()).isEqualTo(1);
    }

    @Test
    void failClosedDeniesWithRetryAfter() {
        GuardedRateLimiter guard = guardWithCentralDown(2);
        Decision d = guard.check(TAG, cfg, FailMode.CLOSED);
        assertThat(d.allowed()).isFalse();
        assertThat(d.retryAfterSeconds()).isEqualTo(1);
        assertThat(d.fallback()).isTrue();
    }

    @Test
    void localShareAllowsOnlyThisPopsShare() {
        // capacity 10 over 2 POPs -> bucket of 5 tokens, refilling at 2.5/s.
        GuardedRateLimiter guard = guardWithCentralDown(2);
        int allowed = 0;
        for (int i = 0; i < 20; i++) {
            if (guard.check(TAG, cfg, FailMode.LOCAL_SHARE).allowed()) {
                allowed++;
            }
        }
        assertThat(allowed).isEqualTo(5);
        clock.advance(2_000); // 2.5/s * 2 s = 5 tokens
        assertThat(guard.check(TAG, cfg, FailMode.LOCAL_SHARE).allowed()).isTrue();
    }

    @Test
    void localStoreFailureAlsoAppliesFailMode() {
        LeaseStore broken = new LeaseStore() {
            public long spend(String k, long n) {
                throw new IllegalStateException("local redis down");
            }

            public void credit(String k, long t, long ttl) {
            }

            public boolean tryAcquireRenewal(String k, long ttl) {
                return true;
            }

            public void releaseRenewal(String k) {
            }
        };
        LeasingRateLimiter limiter = new LeasingRateLimiter(broken,
                new InMemoryCentralBucket(clock), Runnable::run);
        GuardedRateLimiter guard = new GuardedRateLimiter(limiter, clock, 1);

        assertThat(guard.check(TAG, cfg, FailMode.OPEN).allowed()).isTrue();
        assertThat(guard.check(TAG, cfg, FailMode.CLOSED).allowed()).isFalse();
    }

    @Test
    void healthyLimiterDoesNotUseFailMode() {
        LeasingRateLimiter limiter = new LeasingRateLimiter(new InMemoryLeaseStore(clock),
                new InMemoryCentralBucket(clock), Runnable::run);
        GuardedRateLimiter guard = new GuardedRateLimiter(limiter, clock, 1);

        Decision d = guard.check(TAG, cfg, FailMode.CLOSED);
        assertThat(d.allowed()).isTrue();
        assertThat(d.fallback()).isFalse();
        assertThat(guard.fallbackCount()).isZero();
    }
}
