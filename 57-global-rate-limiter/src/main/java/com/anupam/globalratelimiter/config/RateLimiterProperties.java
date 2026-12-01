package com.anupam.globalratelimiter.config;

import com.anupam.globalratelimiter.core.FailMode;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.Map;

/**
 * Configuration under the {@code rate-limiter} prefix.
 *
 * @param store          {@code redis} (default) or {@code memory}
 * @param central        connection settings of the central Redis
 * @param useServerClock true to let the Lua script read the central Redis clock
 * @param popCount       number of POPs sharing a limit, used by the LOCAL_SHARE fallback
 * @param policies       named policies referenced by {@code @RateLimited}
 * @author Anupam
 */
@ConfigurationProperties(prefix = "rate-limiter")
public record RateLimiterProperties(
        @DefaultValue("redis") String store,
        @DefaultValue Central central,
        @DefaultValue("true") boolean useServerClock,
        @DefaultValue("3") int popCount,
        @DefaultValue Map<String, Policy> policies) {

    /**
     * Central Redis connection.
     *
     * @param host    host name
     * @param port    port
     * @param timeout command timeout, kept short so a slow central region cannot hold threads
     */
    public record Central(@DefaultValue("localhost") String host,
                          @DefaultValue("6380") int port,
                          @DefaultValue("100ms") Duration timeout) {
    }

    /**
     * One named policy.
     *
     * @param capacity   burst size of the central bucket
     * @param ratePerSec refill rate per second
     * @param leaseSize  tokens per lease
     * @param lowWater   renewal threshold
     * @param leaseTtl   lease lifetime
     * @param failMode   behavior when the limiter cannot answer
     */
    public record Policy(long capacity,
                         double ratePerSec,
                         @DefaultValue("5") long leaseSize,
                         @DefaultValue("1") long lowWater,
                         @DefaultValue("2s") Duration leaseTtl,
                         @DefaultValue("OPEN") FailMode failMode) {
    }

    /**
     * Whether the Redis-backed stores are selected.
     *
     * @return true unless store is {@code memory}
     */
    public boolean redisStore() {
        return !"memory".equalsIgnoreCase(store);
    }
}
