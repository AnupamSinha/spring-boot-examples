package com.anupam.globalratelimiter.core;

/**
 * Thrown when the lease limiter cannot produce an answer: the lease is empty and the
 * central bucket cannot be reached. The caller applies the route's {@link FailMode}.
 *
 * @author Anupam
 */
public class LimiterUnavailableException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message the detail message
     */
    public LimiterUnavailableException(String message) {
        super(message);
    }
}
