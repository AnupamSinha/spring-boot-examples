package com.anupam.globalratelimiter.redis;

import com.anupam.globalratelimiter.core.CentralBucket;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Clock;
import java.util.List;

/**
 * {@link CentralBucket} backed by the atomic Lua script {@code scripts/token_bucket.lua}.
 *
 * <p>Script contract: KEYS[1] is the bucket key. ARGV is capacity, refill per second, requested
 * tokens and the current time in milliseconds (empty string means the Redis server clock).
 * The result is {@code [granted, remaining, retryAfterMs]}.</p>
 *
 * @author Anupam
 */
@SuppressWarnings("rawtypes")
public class RedisCentralBucket implements CentralBucket {

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<List> script;
    private final Clock clock;

    /**
     * Creates the bucket client.
     *
     * @param redis  template for the central Redis
     * @param script the token bucket script
     * @param clock  clock whose time is passed as ARGV[4], or null to use the Redis server clock
     */
    public RedisCentralBucket(StringRedisTemplate redis, DefaultRedisScript<List> script, Clock clock) {
        this.redis = redis;
        this.script = script;
        this.clock = clock;
    }

    @Override
    public Grant take(String bucketKey, long capacity, double ratePerSec, long requested) {
        String now = clock == null ? "" : Long.toString(clock.millis());
        List<?> r = redis.execute(script, List.of(bucketKey),
                Long.toString(capacity), Double.toString(ratePerSec), Long.toString(requested), now);
        if (r == null || r.size() != 3) {
            throw new IllegalStateException("Unexpected script result: " + r);
        }
        return new Grant(((Number) r.get(0)).longValue(),
                ((Number) r.get(1)).longValue(),
                ((Number) r.get(2)).longValue());
    }
}
