package com.anupam.globalratelimiter.memory;

import com.anupam.globalratelimiter.core.CentralBucket;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

/**
 * In-memory token bucket that follows the same arithmetic as {@code scripts/token_bucket.lua}:
 * a full bucket on first use, refill by elapsed time capped at capacity, partial grants, a clock
 * that never moves the stored timestamp backwards, and a retry hint when nothing is granted.
 * Used by unit tests (with a fake {@link Clock}) and by the {@code memory} store mode.
 *
 * <p>This class mirrors the script by construction. Only the Redis integration test checks the
 * script itself.</p>
 *
 * @author Anupam
 */
public class InMemoryCentralBucket implements CentralBucket {

    private static final class State {
        double tokens;
        long tsMs;
    }

    private final Clock clock;
    private final Map<String, State> buckets = new HashMap<>();

    /**
     * Creates a bucket store.
     *
     * @param clock time source
     */
    public InMemoryCentralBucket(Clock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized Grant take(String bucketKey, long capacity, double ratePerSec, long requested) {
        long now = clock.millis();
        State s = buckets.get(bucketKey);
        if (s == null) {
            s = new State();
            s.tokens = capacity;
            s.tsMs = now;
            buckets.put(bucketKey, s);
        }
        long elapsedMs = Math.max(0, now - s.tsMs);
        double tokens = Math.min((double) capacity, s.tokens + elapsedMs * ratePerSec / 1000.0);

        long granted = Math.min(requested, (long) Math.floor(tokens));
        tokens -= granted;

        s.tokens = tokens;
        s.tsMs = Math.max(now, s.tsMs);

        long retryAfterMs = 0;
        if (granted == 0) {
            retryAfterMs = (long) Math.ceil((1 - tokens) * 1000.0 / ratePerSec);
        }
        return new Grant(granted, (long) Math.floor(tokens), retryAfterMs);
    }
}
