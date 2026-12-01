package com.anupam.redisstreams.core;

/**
 * Decides when a failing message stops being retried. The attempt count is the delivery count
 * Redis keeps in the pending entries list: it is 1 after the first read and goes up by one on
 * every XCLAIM.
 *
 * @param maxAttempts total deliveries allowed before the message is dead-lettered, at least 1
 * @author Anupam
 */
public record RetryPolicy(int maxAttempts) {

    /**
     * Validates the limit.
     *
     * @param maxAttempts total deliveries allowed
     */
    public RetryPolicy {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1");
        }
    }

    /**
     * Tells whether a message that just failed should be dead-lettered.
     *
     * @param deliveryCount deliveries so far, including the one that just failed
     * @return {@code true} if no further attempt is allowed
     */
    public boolean isExhausted(long deliveryCount) {
        return deliveryCount >= maxAttempts;
    }
}
