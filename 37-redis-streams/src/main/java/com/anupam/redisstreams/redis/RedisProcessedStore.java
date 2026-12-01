package com.anupam.redisstreams.redis;

import com.anupam.redisstreams.core.ProcessedStore;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;

/**
 * {@link ProcessedStore} backed by Redis keys with a TTL ({@code SET key 1 NX EX ttl}).
 * The TTL bounds how long a duplicate can still be detected.
 *
 * @author Anupam
 */
public class RedisProcessedStore implements ProcessedStore {

    private static final String PREFIX = "processed:";

    private final StringRedisTemplate template;
    private final Duration ttl;

    /**
     * Creates the store.
     *
     * @param template Redis template
     * @param ttl      how long a processed marker is kept
     */
    public RedisProcessedStore(StringRedisTemplate template, Duration ttl) {
        this.template = template;
        this.ttl = ttl;
    }

    @Override
    public boolean isProcessed(String key) {
        return Boolean.TRUE.equals(template.hasKey(PREFIX + key));
    }

    @Override
    public void markProcessed(String key) {
        template.opsForValue().setIfAbsent(PREFIX + key, "1", ttl);
    }
}
