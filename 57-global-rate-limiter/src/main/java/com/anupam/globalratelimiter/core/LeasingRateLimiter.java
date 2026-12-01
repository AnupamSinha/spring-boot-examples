package com.anupam.globalratelimiter.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * Two-tier limiter. The request path spends tokens from a local lease. When the balance is at or
 * below the low-water mark, one renewal per key takes a block of tokens from the central bucket.
 *
 * <p>Over-limit bound: a POP only starts a renewal when its balance is at or below
 * {@code lowWater}, and a renewal adds at most {@code leaseSize}. With one renewal at a time per key
 * (the renewal lock), a POP holds at most {@code lowWater + leaseSize} tokens. With N lease holders,
 * the tokens held across all POPs are at most {@code N * (lowWater + leaseSize)}. Tokens only come
 * from the central bucket, so for a window of length W the admitted count is at most
 * {@code heldAtStart + capacity + ratePerSec * W}. The excess over an ideal single bucket does not
 * grow with W. Unspent tokens expire with the lease TTL.</p>
 *
 * <p>If the lease is empty and the last central call failed, the limiter throws
 * {@link LimiterUnavailableException} so the caller can apply a {@link FailMode}.</p>
 *
 * @author Anupam
 */
public class LeasingRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(LeasingRateLimiter.class);

    /** Default lifetime of the renewal lock. Must exceed the central command timeout. */
    public static final long DEFAULT_RENEW_LOCK_MS = 500;

    private final LeaseStore leases;
    private final CentralBucket central;
    private final Executor renewals;
    private final long renewLockMs;
    private volatile boolean centralFailing;

    /**
     * Creates a limiter with the default renewal lock lifetime.
     *
     * @param leases   local lease storage
     * @param central  central token bucket
     * @param renewals executor for background renewals
     */
    public LeasingRateLimiter(LeaseStore leases, CentralBucket central, Executor renewals) {
        this(leases, central, renewals, DEFAULT_RENEW_LOCK_MS);
    }

    /**
     * Creates a limiter.
     *
     * @param leases      local lease storage
     * @param central     central token bucket
     * @param renewals    executor for background renewals
     * @param renewLockMs lifetime of the renewal lock in milliseconds
     */
    public LeasingRateLimiter(LeaseStore leases, CentralBucket central, Executor renewals, long renewLockMs) {
        this.leases = leases;
        this.central = central;
        this.renewals = renewals;
        this.renewLockMs = renewLockMs;
    }

    /**
     * Checks one request against the lease for a tag and policy.
     *
     * @param tag the client identity, used as the Redis hash tag
     * @param cfg the policy parameters
     * @return the decision
     * @throws LimiterUnavailableException if the lease is empty and the central bucket is failing
     */
    public Decision check(String tag, LimitConfig cfg) {
        String leaseKey = KeyNames.lease(tag, cfg.name());
        long left = leases.spend(leaseKey, 1);

        if (left >= 0) {
            if (left <= cfg.lowWater()) {
                renewAsync(tag, cfg);
            }
            return Decision.allow(left);
        }

        // Lease empty or never created. The holder of the renewal lock renews inline once,
        // so a cold key does not get a 429 on its first request.
        CentralBucket.Grant grant = null;
        if (leases.tryAcquireRenewal(KeyNames.renewing(tag, cfg.name()), renewLockMs)) {
            grant = renew(tag, cfg);
            if (grant != null && grant.granted() > 0) {
                left = leases.spend(leaseKey, 1);
                if (left >= 0) {
                    return Decision.allow(left);
                }
            }
        }
        if (centralFailing) {
            throw new LimiterUnavailableException("Lease empty and central bucket unavailable");
        }
        int retry = 1;
        if (grant != null && grant.retryAfterMs() > 0) {
            retry = (int) Math.min(Integer.MAX_VALUE, (grant.retryAfterMs() + 999) / 1000);
        }
        return Decision.deny(retry);
    }

    /**
     * Whether the last central call failed.
     *
     * @return true if the central bucket is currently considered unreachable
     */
    public boolean isCentralFailing() {
        return centralFailing;
    }

    private void renewAsync(String tag, LimitConfig cfg) {
        String lockKey = KeyNames.renewing(tag, cfg.name());
        if (!leases.tryAcquireRenewal(lockKey, renewLockMs)) {
            return;
        }
        try {
            renewals.execute(() -> renew(tag, cfg));
        } catch (RejectedExecutionException e) {
            leases.releaseRenewal(lockKey);
            log.warn("Renewal queue full, dropping renewal for policy {}", cfg.name());
        }
    }

    /**
     * Takes a lease from the central bucket. The caller must hold the renewal lock. The lock is
     * released only after tokens were credited. After a failure or an empty grant it stays until
     * its TTL, which limits how often a struggling central bucket is called.
     */
    private CentralBucket.Grant renew(String tag, LimitConfig cfg) {
        CentralBucket.Grant grant;
        try {
            grant = central.take(KeyNames.bucket(tag, cfg.name()),
                    cfg.capacity(), cfg.ratePerSec(), cfg.leaseSize());
            centralFailing = false;
        } catch (RuntimeException e) {
            centralFailing = true;
            log.warn("Lease renewal failed for policy {}: {}", cfg.name(), e.toString());
            return null;
        }
        if (grant.granted() > 0) {
            leases.credit(KeyNames.lease(tag, cfg.name()), grant.granted(), cfg.leaseTtlMs());
            leases.releaseRenewal(KeyNames.renewing(tag, cfg.name()));
        }
        return grant;
    }
}
