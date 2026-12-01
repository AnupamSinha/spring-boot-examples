package com.anupam.taskqueue.core;

import java.time.Duration;
import java.util.function.DoubleSupplier;

/**
 * Exponential backoff with jitter. The delay before the next try is
 * {@code min(maxDelay, baseDelay * 2^(attempt-1))}, reduced by a random fraction of up to
 * {@code jitter}. Jitter only shortens the delay, so {@code maxDelay} is a hard cap.
 *
 * @param baseDelay delay after the first failed attempt
 * @param maxDelay  upper bound for any delay
 * @param jitter    0 for no jitter, 0.2 to subtract up to 20 percent
 * @author Anupam
 */
public record RetryPolicy(Duration baseDelay, Duration maxDelay, double jitter) {

    /**
     * Validates the parameters.
     */
    public RetryPolicy {
        if (baseDelay.isNegative() || baseDelay.isZero()) {
            throw new IllegalArgumentException("baseDelay must be positive");
        }
        if (maxDelay.compareTo(baseDelay) < 0) {
            throw new IllegalArgumentException("maxDelay must be >= baseDelay");
        }
        if (jitter < 0 || jitter > 1) {
            throw new IllegalArgumentException("jitter must be between 0 and 1");
        }
    }

    /**
     * Delay before the next try.
     *
     * @param attempt the attempt that just failed, starting at 1
     * @param random  source of numbers in [0, 1)
     * @return the delay
     */
    public Duration delayAfterAttempt(int attempt, DoubleSupplier random) {
        if (attempt < 1) {
            throw new IllegalArgumentException("attempt must be >= 1");
        }
        long max = maxDelay.toMillis();
        long exp;
        // Past 2^30 the cap has long been reached; this avoids shift overflow.
        if (attempt > 31) {
            exp = max;
        } else {
            exp = Math.min(max, baseDelay.toMillis() * (1L << (attempt - 1)));
        }
        double factor = 1.0 - jitter * random.getAsDouble();
        return Duration.ofMillis(Math.max(0, (long) (exp * factor)));
    }
}
