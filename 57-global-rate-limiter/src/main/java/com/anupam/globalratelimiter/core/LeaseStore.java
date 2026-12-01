package com.anupam.globalratelimiter.core;

/**
 * Local (per POP) storage for lease balances and the one-renewal-at-a-time lock.
 * There is an in-memory implementation for tests and a Redis implementation for a POP.
 *
 * @author Anupam
 */
public interface LeaseStore {

    /**
     * Spends {@code n} tokens if the balance covers it.
     *
     * @param leaseKey full lease key
     * @param n        tokens to spend
     * @return the new balance, or -1 if the balance is too low (nothing is spent)
     */
    long spend(String leaseKey, long n);

    /**
     * Adds tokens and refreshes the lease TTL for the whole balance.
     *
     * @param leaseKey full lease key
     * @param tokens   tokens to add
     * @param ttlMs    time to live in milliseconds
     */
    void credit(String leaseKey, long tokens, long ttlMs);

    /**
     * Tries to take the renewal lock for a key.
     *
     * @param lockKey full lock key
     * @param ttlMs   lock lifetime in milliseconds, so a crashed holder cannot block forever
     * @return true if the caller now holds the lock
     */
    boolean tryAcquireRenewal(String lockKey, long ttlMs);

    /**
     * Releases the renewal lock.
     *
     * @param lockKey full lock key
     */
    void releaseRenewal(String lockKey);
}
