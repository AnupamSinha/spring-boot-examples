package com.anupam.globalratelimiter.config;

import com.anupam.globalratelimiter.core.CentralBucket;
import com.anupam.globalratelimiter.core.GuardedRateLimiter;
import com.anupam.globalratelimiter.core.LeaseStore;
import com.anupam.globalratelimiter.core.LeasingRateLimiter;
import com.anupam.globalratelimiter.memory.InMemoryCentralBucket;
import com.anupam.globalratelimiter.memory.InMemoryLeaseStore;
import com.anupam.globalratelimiter.redis.RedisCentralBucket;
import com.anupam.globalratelimiter.redis.RedisLeaseStore;
import com.anupam.globalratelimiter.web.PolicyRegistry;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Wires the limiter. The local Redis uses Spring Boot's auto-configured
 * {@link StringRedisTemplate} (from {@code spring.data.redis.*}). The central Redis gets its own
 * connection, created here and not exposed as a {@code RedisConnectionFactory} bean, because a
 * second factory bean would make Boot's auto-configured local factory back off.
 *
 * @author Anupam
 */
@Configuration
@EnableConfigurationProperties(RateLimiterProperties.class)
public class RateLimiterConfig {

    /**
     * System clock.
     *
     * @return the clock
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Policy lookup built from properties.
     *
     * @param props the bound properties
     * @return the registry
     */
    @Bean
    public PolicyRegistry policyRegistry(RateLimiterProperties props) {
        return PolicyRegistry.fromProperties(props);
    }

    /**
     * Small bounded pool for lease renewals. A full queue rejects the task, and the limiter then
     * releases the renewal lock so the next request can try again.
     *
     * @return the executor
     */
    @Bean("renewalExecutor")
    public Executor renewalExecutor() {
        ThreadPoolTaskExecutor ex = new ThreadPoolTaskExecutor();
        ex.setCorePoolSize(4);
        ex.setMaxPoolSize(8);
        ex.setQueueCapacity(1000);
        ex.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        ex.setThreadNamePrefix("lease-renew-");
        ex.initialize();
        return ex;
    }

    /**
     * Lease limiter with the fail modes applied around it.
     *
     * @param leases   local lease store
     * @param central  central bucket
     * @param renewals renewal executor
     * @param clock    clock for the LOCAL_SHARE fallback
     * @param props    properties
     * @return the guarded limiter
     */
    @Bean
    public GuardedRateLimiter guardedRateLimiter(LeaseStore leases, CentralBucket central,
                                                 Executor renewalExecutor, Clock clock,
                                                 RateLimiterProperties props) {
        return new GuardedRateLimiter(new LeasingRateLimiter(leases, central, renewalExecutor),
                clock, props.popCount());
    }

    /**
     * Redis-backed stores: leases in the local Redis, token bucket in the central Redis.
     */
    @Configuration
    @ConditionalOnProperty(name = "rate-limiter.store", havingValue = "redis", matchIfMissing = true)
    static class RedisStores {

        @Bean
        @SuppressWarnings("rawtypes")
        DefaultRedisScript<List> tokenBucketScript() {
            DefaultRedisScript<List> script = new DefaultRedisScript<>();
            script.setLocation(new ClassPathResource("scripts/token_bucket.lua"));
            script.setResultType(List.class);
            return script;
        }

        @Bean
        CentralRedis centralRedis(RateLimiterProperties props) {
            return new CentralRedis(props.central());
        }

        @Bean
        LeaseStore leaseStore(StringRedisTemplate localRedis) {
            return new RedisLeaseStore(localRedis);
        }

        @Bean
        @SuppressWarnings("rawtypes")
        CentralBucket centralBucket(CentralRedis centralRedis, DefaultRedisScript<List> tokenBucketScript,
                                    Clock clock, RateLimiterProperties props) {
            return new RedisCentralBucket(centralRedis.template(), tokenBucketScript,
                    props.useServerClock() ? null : clock);
        }
    }

    /**
     * In-memory stores for running without Redis. State is per JVM, so this mode does not
     * enforce one limit across instances.
     */
    @Configuration
    @ConditionalOnProperty(name = "rate-limiter.store", havingValue = "memory")
    static class MemoryStores {

        @Bean
        LeaseStore leaseStore(Clock clock) {
            return new InMemoryLeaseStore(clock);
        }

        @Bean
        CentralBucket centralBucket(Clock clock) {
            return new InMemoryCentralBucket(clock);
        }
    }

    /**
     * Owns the connection to the central Redis and closes it on shutdown.
     */
    static class CentralRedis implements DisposableBean {

        private final LettuceConnectionFactory factory;
        private final StringRedisTemplate template;

        CentralRedis(RateLimiterProperties.Central central) {
            LettuceClientConfiguration client = LettuceClientConfiguration.builder()
                    .commandTimeout(central.timeout())
                    .build();
            this.factory = new LettuceConnectionFactory(
                    new RedisStandaloneConfiguration(central.host(), central.port()), client);
            this.factory.afterPropertiesSet();
            this.template = new StringRedisTemplate(factory);
        }

        StringRedisTemplate template() {
            return template;
        }

        @Override
        public void destroy() {
            factory.destroy();
        }
    }
}
