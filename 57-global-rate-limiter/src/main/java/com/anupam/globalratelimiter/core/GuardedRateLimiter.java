package com.anupam.globalratelimiter.core;

import com.anupam.globalratelimiter.memory.InMemoryCentralBucket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Wraps {@link LeasingRateLimiter} and applies the route's {@link FailMode} when the limiter
 * throws (local store down, or lease empty with the central bucket failing).
 *
 * @author Anupam
 */
public class GuardedRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(GuardedRateLimiter.class);

    private final LeasingRateLimiter limiter;
    private final InMemoryCentralBucket localShare;
    private final int popCount;
    private final AtomicLong fallbacks = new AtomicLong();

    /**
     * Creates the guard.
     *
     * @param limiter  the lease limiter
     * @param clock    clock for the in-process LOCAL_SHARE buckets
     * @param popCount number of POPs sharing a limit, used to size the LOCAL_SHARE bucket
     */
    public GuardedRateLimiter(LeasingRateLimiter limiter, Clock clock, int popCount) {
        this.limiter = limiter;
        this.localShare = new InMemoryCentralBucket(clock);
        this.popCount = Math.max(1, popCount);
    }

    /**
     * Checks a request and applies the fail mode if the limiter is unavailable.
     *
     * @param tag  client identity
     * @param cfg  policy parameters
     * @param mode behavior when the limiter cannot answer
     * @return the decision, marked as a fallback when a fail mode produced it
     */
    public Decision check(String tag, LimitConfig cfg, FailMode mode) {
        try {
            return limiter.check(tag, cfg);
        } catch (RuntimeException e) {
            fallbacks.incrementAndGet();
            log.error("Limiter unavailable for policy {}, applying {}: {}", cfg.name(), mode, e.toString());
            return switch (mode) {
                case OPEN -> Decision.allow(0).asFallback();
                case CLOSED -> Decision.deny(1).asFallback();
                case LOCAL_SHARE -> localShare(tag, cfg).asFallback();
            };
        }
    }

    /**
     * Number of times a fail mode was applied.
     *
     * @return the fallback count
     */
    public long fallbackCount() {
        return fallbacks.get();
    }

    private Decision localShare(String tag, LimitConfig cfg) {
        long capacity = Math.max(1, (cfg.capacity() + popCount - 1) / popCount);
        double rate = cfg.ratePerSec() / popCount;
        CentralBucket.Grant g = localShare.take("local:" + KeyNames.bucket(tag, cfg.name()), capacity, rate, 1);
        if (g.granted() > 0) {
            return Decision.allow(g.remaining());
        }
        return Decision.deny((int) Math.min(Integer.MAX_VALUE, (g.retryAfterMs() + 999) / 1000));
    }
}
