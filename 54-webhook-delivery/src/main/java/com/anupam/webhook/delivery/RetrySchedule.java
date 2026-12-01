package com.anupam.webhook.delivery;

import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/** Widening retry delays with up to 20% jitter. Example values, tune for your consumers. */
@Component
public class RetrySchedule {

    private static final long[] DELAYS_SECONDS = {10, 60, 300, 1_800, 7_200, 21_600, 43_200};
    private static final long MAX_RETRY_AFTER_SECONDS = 3_600;
    private static final double MAX_JITTER = 0.2;

    /**
     * Seconds to wait after the given failed attempt (1-based).
     * A consumer's Retry-After is honored but capped at one hour.
     */
    public long delaySeconds(int failedAttemptNumber, Long retryAfterSeconds) {
        return delaySeconds(failedAttemptNumber, retryAfterSeconds, ThreadLocalRandom.current().nextDouble());
    }

    /** Deterministic variant: {@code jitterFraction} in [0, 1) scales the 20% jitter. */
    long delaySeconds(int failedAttemptNumber, Long retryAfterSeconds, double jitterFraction) {
        long base = baseDelaySeconds(failedAttemptNumber);
        long scheduled = base + (long) (base * MAX_JITTER * jitterFraction);
        if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            return Math.max(scheduled, Math.min(retryAfterSeconds, MAX_RETRY_AFTER_SECONDS));
        }
        return scheduled;
    }

    /** Base delay without jitter. Attempts outside the table clamp to the first or last entry. */
    public static long baseDelaySeconds(int failedAttemptNumber) {
        int index = Math.max(Math.min(failedAttemptNumber, DELAYS_SECONDS.length) - 1, 0);
        return DELAYS_SECONDS[index];
    }
}
