package com.anupam.taskqueue.core;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RetryPolicyTest {

    private final RetryPolicy noJitter = new RetryPolicy(Duration.ofSeconds(1), Duration.ofMinutes(5), 0);

    @Test
    void doublesEachAttemptWithoutJitter() {
        assertThat(noJitter.delayAfterAttempt(1, () -> 0.5)).isEqualTo(Duration.ofSeconds(1));
        assertThat(noJitter.delayAfterAttempt(2, () -> 0.5)).isEqualTo(Duration.ofSeconds(2));
        assertThat(noJitter.delayAfterAttempt(3, () -> 0.5)).isEqualTo(Duration.ofSeconds(4));
        assertThat(noJitter.delayAfterAttempt(4, () -> 0.5)).isEqualTo(Duration.ofSeconds(8));
    }

    @Test
    void isCappedAtMaxDelay() {
        assertThat(noJitter.delayAfterAttempt(9, () -> 0)).isEqualTo(Duration.ofSeconds(256));
        assertThat(noJitter.delayAfterAttempt(10, () -> 0)).isEqualTo(Duration.ofMinutes(5));
        assertThat(noJitter.delayAfterAttempt(1_000, () -> 0)).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void jitterOnlyShortensTheDelay() {
        RetryPolicy jittered = new RetryPolicy(Duration.ofSeconds(10), Duration.ofMinutes(5), 0.2);

        assertThat(jittered.delayAfterAttempt(1, () -> 0.0)).isEqualTo(Duration.ofSeconds(10));
        assertThat(jittered.delayAfterAttempt(1, () -> 0.5)).isEqualTo(Duration.ofSeconds(9));
        assertThat(jittered.delayAfterAttempt(1, () -> 0.999999)).isGreaterThanOrEqualTo(Duration.ofSeconds(8));
        assertThat(jittered.delayAfterAttempt(1, () -> 0.999999)).isLessThan(Duration.ofSeconds(8).plusMillis(10));
    }

    @Test
    void jitterNeverExceedsTheCap() {
        RetryPolicy jittered = new RetryPolicy(Duration.ofSeconds(1), Duration.ofSeconds(30), 0.5);
        for (int attempt = 1; attempt < 50; attempt++) {
            assertThat(jittered.delayAfterAttempt(attempt, () -> 0.0)).isLessThanOrEqualTo(Duration.ofSeconds(30));
        }
    }

    @Test
    void rejectsInvalidParameters() {
        assertThatThrownBy(() -> new RetryPolicy(Duration.ZERO, Duration.ofSeconds(1), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RetryPolicy(Duration.ofSeconds(2), Duration.ofSeconds(1), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RetryPolicy(Duration.ofSeconds(1), Duration.ofSeconds(1), 1.5))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> noJitter.delayAfterAttempt(0, () -> 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
