package com.anupam.webhook.delivery;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.LongSupplier;

/**
 * Per-key fixed-window rate limiter (one-second windows). Per node only: with N nodes the
 * effective rate can be N times the limit.
 */
public class PerKeyRateLimiter {

    private record Window(long second, int count) {
    }

    private final ConcurrentMap<Long, Window> windows = new ConcurrentHashMap<>();
    private final LongSupplier epochSeconds;

    /** Creates a limiter reading time from the given supplier of epoch seconds. */
    public PerKeyRateLimiter(LongSupplier epochSeconds) {
        this.epochSeconds = epochSeconds;
    }

    /** Takes a permit for {@code key} if fewer than {@code limitPerSecond} were taken this second. */
    public boolean tryAcquire(long key, int limitPerSecond) {
        long now = epochSeconds.getAsLong();
        boolean[] allowed = {false};
        windows.compute(key, (k, w) -> {
            if (w == null || w.second() != now) {
                allowed[0] = limitPerSecond > 0;
                return new Window(now, allowed[0] ? 1 : 0);
            }
            if (w.count() < limitPerSecond) {
                allowed[0] = true;
                return new Window(now, w.count() + 1);
            }
            return w;
        });
        return allowed[0];
    }
}
