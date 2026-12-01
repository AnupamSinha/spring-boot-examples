package com.anupam.globalratelimiter.core;

/**
 * What a route does when the limiter itself cannot give an answer.
 *
 * @author Anupam
 */
public enum FailMode {
    /** Allow the request. Suited to routes where an outage matters more than a brief overshoot. */
    OPEN,
    /** Deny the request. Suited to login or metered routes where overage has a real cost. */
    CLOSED,
    /** Fall back to an in-process token bucket holding this POP's share (limit divided by POP count). */
    LOCAL_SHARE
}
