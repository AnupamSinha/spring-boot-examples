package com.anupam.globalratelimiter.core;

/**
 * Token bucket and lease parameters for one policy.
 *
 * @param name       policy name, used as part of the Redis key (must not contain braces)
 * @param capacity   maximum tokens the central bucket holds (burst size)
 * @param ratePerSec tokens added to the central bucket per second
 * @param leaseSize  tokens requested from the central bucket per renewal
 * @param lowWater   a renewal starts when the local balance is at or below this value
 * @param leaseTtlMs lifetime of the local balance after the last credit, in milliseconds
 * @author Anupam
 */
public record LimitConfig(String name, long capacity, double ratePerSec,
                          long leaseSize, long lowWater, long leaseTtlMs) {

    /**
     * Validates the parameters.
     */
    public LimitConfig {
        if (name == null || name.isBlank() || name.contains("{") || name.contains("}")) {
            throw new IllegalArgumentException("Invalid policy name: " + name);
        }
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be >= 1");
        }
        if (!(ratePerSec > 0)) {
            throw new IllegalArgumentException("ratePerSec must be > 0");
        }
        if (leaseSize < 1) {
            throw new IllegalArgumentException("leaseSize must be >= 1");
        }
        if (lowWater < 0) {
            throw new IllegalArgumentException("lowWater must be >= 0");
        }
        if (leaseTtlMs < 1) {
            throw new IllegalArgumentException("leaseTtlMs must be >= 1");
        }
    }

    /**
     * Upper bound on the tokens one POP can hold at any instant: lowWater + leaseSize.
     * A renewal only starts when the balance is at or below lowWater and adds at most leaseSize,
     * provided one renewal runs at a time per key.
     *
     * @return the per-POP held-token bound
     */
    public long maxHeldPerPop() {
        return lowWater + leaseSize;
    }
}
