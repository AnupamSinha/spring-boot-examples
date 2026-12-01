package com.anupam.globalratelimiter.redis;

import com.anupam.globalratelimiter.core.LeaseStore;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;
import java.util.List;

/**
 * {@link LeaseStore} backed by the POP's local Redis. Spend and credit are small Lua scripts so
 * each is atomic. Every key is passed in KEYS.
 *
 * @author Anupam
 */
public class RedisLeaseStore implements LeaseStore {

    /** KEYS[1] lease key, ARGV[1] tokens. Returns the new balance or -1. */
    private static final DefaultRedisScript<Long> SPEND = new DefaultRedisScript<>("""
            local balance = tonumber(redis.call('GET', KEYS[1]) or '0')
            local n = tonumber(ARGV[1])
            if balance >= n then
              return redis.call('DECRBY', KEYS[1], n)
            end
            return -1
            """, Long.class);

    /** KEYS[1] lease key, ARGV[1] tokens, ARGV[2] ttl in ms. Returns the new balance. */
    private static final DefaultRedisScript<Long> CREDIT = new DefaultRedisScript<>("""
            local balance = redis.call('INCRBY', KEYS[1], ARGV[1])
            redis.call('PEXPIRE', KEYS[1], ARGV[2])
            return balance
            """, Long.class);

    private final StringRedisTemplate local;

    /**
     * Creates the store.
     *
     * @param local template for the local (POP) Redis
     */
    public RedisLeaseStore(StringRedisTemplate local) {
        this.local = local;
    }

    @Override
    public long spend(String leaseKey, long n) {
        Long result = local.execute(SPEND, List.of(leaseKey), Long.toString(n));
        if (result == null) {
            throw new IllegalStateException("No result from lease spend script");
        }
        return result;
    }

    @Override
    public void credit(String leaseKey, long tokens, long ttlMs) {
        local.execute(CREDIT, List.of(leaseKey), Long.toString(tokens), Long.toString(ttlMs));
    }

    @Override
    public boolean tryAcquireRenewal(String lockKey, long ttlMs) {
        return Boolean.TRUE.equals(local.opsForValue().setIfAbsent(lockKey, "1", Duration.ofMillis(ttlMs)));
    }

    @Override
    public void releaseRenewal(String lockKey) {
        local.delete(lockKey);
    }
}
