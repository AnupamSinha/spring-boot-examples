package com.anupam.globalratelimiter.core;

import com.anupam.globalratelimiter.memory.InMemoryCentralBucket;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Token bucket arithmetic with a fake clock. The same scenarios run against real Redis in
 * {@code TokenBucketScriptRedisTest}.
 *
 * @author Anupam
 */
class InMemoryTokenBucketTest {

    private final MutableClock clock = new MutableClock(1_000_000L);
    private final InMemoryCentralBucket bucket = new InMemoryCentralBucket(clock);

    @Test
    void allowsUpToCapacityThenDenies() {
        for (int i = 0; i < 10; i++) {
            assertThat(bucket.take("k1", 10, 1, 1).granted()).isEqualTo(1);
        }
        CentralBucket.Grant denied = bucket.take("k1", 10, 1, 1);
        assertThat(denied.granted()).isZero();
        assertThat(denied.retryAfterMs()).isEqualTo(1000);
    }

    @Test
    void refillsWithTime() {
        bucket.take("k2", 10, 1, 10);
        assertThat(bucket.take("k2", 10, 1, 1).granted()).isZero();
        clock.advance(3_000);
        assertThat(bucket.take("k2", 10, 1, 5).granted()).isEqualTo(3);
    }

    @Test
    void grantsPartialLeases() {
        bucket.take("k3", 10, 1, 7);
        CentralBucket.Grant g = bucket.take("k3", 10, 1, 50);
        assertThat(g.granted()).isEqualTo(3);
        assertThat(g.remaining()).isZero();
    }

    @Test
    void neverExceedsCapacityAfterLongIdle() {
        bucket.take("k4", 10, 1, 1);
        clock.advance(3_600_000);
        assertThat(bucket.take("k4", 10, 1, 100).granted()).isEqualTo(10);
    }

    @Test
    void fractionalTokensAccumulateAcrossCalls() {
        bucket.take("k5", 10, 1, 10);
        clock.advance(600);
        assertThat(bucket.take("k5", 10, 1, 1).granted()).isZero();
        clock.advance(600);
        assertThat(bucket.take("k5", 10, 1, 1).granted()).isEqualTo(1);
    }

    @Test
    void retryAfterShrinksAsTokensAccumulate() {
        bucket.take("k6", 10, 1, 10);
        clock.advance(400);
        assertThat(bucket.take("k6", 10, 1, 1).retryAfterMs()).isEqualTo(600);
    }

    @Test
    void clockMovingBackwardsDoesNotMintTokens() {
        bucket.take("k7", 10, 1, 10);
        clock.advance(-5_000);
        assertThat(bucket.take("k7", 10, 1, 1).granted()).isZero();
        // Time returns to the original instant: still no tokens, the stored timestamp did not go back.
        clock.advance(5_000);
        assertThat(bucket.take("k7", 10, 1, 1).granted()).isZero();
    }

    @Test
    void keysAreIndependent() {
        bucket.take("a", 2, 1, 2);
        assertThat(bucket.take("a", 2, 1, 1).granted()).isZero();
        assertThat(bucket.take("b", 2, 1, 1).granted()).isEqualTo(1);
    }

    @Test
    void keyNamesShareOneHashTagPerClient() {
        String tag = "key:abc";
        assertThat(KeyNames.bucket(tag, "login")).isEqualTo("rl:{key:abc}:login:bucket");
        assertThat(KeyNames.lease(tag, "login")).startsWith("rl:{key:abc}:");
        assertThat(KeyNames.renewing(tag, "report")).startsWith("rl:{key:abc}:");
    }

    @Test
    void keyNamesRejectBraces() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> KeyNames.bucket("a}b{", "p"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> KeyNames.bucket("a", "p{"));
    }
}
