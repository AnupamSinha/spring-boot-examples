package com.anupam.globalratelimiter.core;

/**
 * The central token bucket that owns the real quota. POPs take blocks of tokens from it.
 *
 * @author Anupam
 */
public interface CentralBucket {

    /**
     * Result of a take.
     *
     * @param granted      tokens granted, from 0 up to the number requested
     * @param remaining    whole tokens left in the bucket
     * @param retryAfterMs 0 if anything was granted, otherwise milliseconds until one token exists
     */
    record Grant(long granted, long remaining, long retryAfterMs) {
    }

    /**
     * Takes up to {@code requested} tokens. Partial grants are allowed.
     *
     * @param bucketKey  full bucket key, see {@link KeyNames#bucket(String, String)}
     * @param capacity   bucket capacity
     * @param ratePerSec refill rate in tokens per second
     * @param requested  tokens wanted, at least 1
     * @return the grant
     */
    Grant take(String bucketKey, long capacity, double ratePerSec, long requested);
}
