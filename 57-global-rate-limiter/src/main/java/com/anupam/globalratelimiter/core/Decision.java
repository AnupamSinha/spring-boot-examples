package com.anupam.globalratelimiter.core;

/**
 * Result of one limiter check.
 *
 * @param allowed           true if the request may proceed
 * @param remaining         tokens left in the local lease (a hint, not a global figure)
 * @param retryAfterSeconds whole seconds the client should wait when denied, otherwise 0
 * @param fallback          true if the answer came from a fail mode instead of the lease limiter
 * @author Anupam
 */
public record Decision(boolean allowed, long remaining, int retryAfterSeconds, boolean fallback) {

    /**
     * Creates an allow decision.
     *
     * @param remaining tokens left in the local lease
     * @return the decision
     */
    public static Decision allow(long remaining) {
        return new Decision(true, remaining, 0, false);
    }

    /**
     * Creates a deny decision.
     *
     * @param retryAfterSeconds seconds to wait, raised to at least 1
     * @return the decision
     */
    public static Decision deny(int retryAfterSeconds) {
        return new Decision(false, 0, Math.max(1, retryAfterSeconds), false);
    }

    /**
     * Returns a copy marked as produced by a fail mode.
     *
     * @return the fallback copy
     */
    public Decision asFallback() {
        return new Decision(allowed, remaining, retryAfterSeconds, true);
    }
}
