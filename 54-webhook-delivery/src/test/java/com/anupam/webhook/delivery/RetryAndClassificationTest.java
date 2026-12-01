package com.anupam.webhook.delivery;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Unit tests for backoff bounds, status classification and the rate limiter. */
class RetryAndClassificationTest {

    private final RetrySchedule schedule = new RetrySchedule();

    @Test
    void delayStaysWithinBaseAndTwentyPercentJitter() {
        long[] bases = {10, 60, 300, 1_800, 7_200, 21_600, 43_200};
        for (int attempt = 1; attempt <= 7; attempt++) {
            long base = bases[attempt - 1];
            for (int i = 0; i < 500; i++) {
                long delay = schedule.delaySeconds(attempt, null);
                assertThat(delay).isBetween(base, base + base / 5);
            }
        }
    }

    @Test
    void jitterEndpointsAreExact() {
        assertThat(schedule.delaySeconds(1, null, 0.0)).isEqualTo(10);
        assertThat(schedule.delaySeconds(1, null, 0.999999)).isEqualTo(11);
        assertThat(schedule.delaySeconds(7, null, 0.0)).isEqualTo(43_200);
    }

    @Test
    void baseDelaysGrowWithEachAttempt() {
        long previous = 0;
        for (int attempt = 1; attempt <= 7; attempt++) {
            long base = RetrySchedule.baseDelaySeconds(attempt);
            assertThat(base).isGreaterThan(previous);
            previous = base;
        }
    }

    @Test
    void attemptsOutsideTheTableClampToFirstOrLastDelay() {
        assertThat(schedule.delaySeconds(50, null, 0.0)).isEqualTo(43_200);
        assertThat(schedule.delaySeconds(0, null, 0.0)).isEqualTo(10);
    }

    @Test
    void retryAfterRaisesTheDelayButIsCapped() {
        assertThat(schedule.delaySeconds(1, 120L, 0.0)).isEqualTo(120);
        assertThat(schedule.delaySeconds(1, 999_999L, 0.0)).isEqualTo(3_600);
        assertThat(schedule.delaySeconds(3, 5L, 0.0)).isEqualTo(300);   // never shorter than the schedule
        assertThat(schedule.delaySeconds(1, -5L, 0.0)).isEqualTo(10);
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 201, 204, 299})
    void twoXxIsDelivered(int status) {
        assertThat(ResponseClassifier.classify(status, 1, 8)).isEqualTo(Outcome.DELIVERED);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 408, 429, 500, 502, 503, 504})
    void transientStatusesRetryUntilAttemptsRunOut(int status) {
        assertThat(ResponseClassifier.classify(status, 1, 8)).isEqualTo(Outcome.RETRY);
        assertThat(ResponseClassifier.classify(status, 7, 8)).isEqualTo(Outcome.RETRY);
        assertThat(ResponseClassifier.classify(status, 8, 8)).isEqualTo(Outcome.DEAD_LETTER);
    }

    @ParameterizedTest
    @ValueSource(ints = {301, 302, 307, 400, 401, 403, 404, 410, 422})
    void permanentStatusesDeadLetterImmediately(int status) {
        assertThat(ResponseClassifier.classify(status, 1, 8)).isEqualTo(Outcome.DEAD_LETTER);
    }

    @Test
    void permanentFailureDeadLettersEvenWithStatusZero() {
        DeliveryResult blocked = DeliveryResult.permanent("blocked", 1);
        assertThat(ResponseClassifier.classify(blocked, 1, 8)).isEqualTo(Outcome.DEAD_LETTER);
        assertThat(ResponseClassifier.classify(DeliveryResult.failure("timeout"), 1, 8)).isEqualTo(Outcome.RETRY);
    }

    @Test
    void helperPredicatesMatchTheTable() {
        assertThat(ResponseClassifier.isRetryable(429)).isTrue();
        assertThat(ResponseClassifier.isRetryable(404)).isFalse();
        assertThat(ResponseClassifier.isSuccess(204)).isTrue();
        assertThat(ResponseClassifier.isSuccess(302)).isFalse();
    }

    @Test
    void rateLimiterAllowsLimitPerSecondPerKeyThenResets() {
        long[] now = {1000};
        PerKeyRateLimiter limiter = new PerKeyRateLimiter(() -> now[0]);
        assertThat(limiter.tryAcquire(1, 2)).isTrue();
        assertThat(limiter.tryAcquire(1, 2)).isTrue();
        assertThat(limiter.tryAcquire(1, 2)).isFalse();
        assertThat(limiter.tryAcquire(2, 2)).as("other key unaffected").isTrue();
        now[0]++;
        assertThat(limiter.tryAcquire(1, 2)).isTrue();
        assertThat(limiter.tryAcquire(3, 0)).as("zero limit blocks").isFalse();
    }
}
