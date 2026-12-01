package com.anupam.globalratelimiter.redis;

import com.anupam.globalratelimiter.core.CentralBucket;
import com.anupam.globalratelimiter.core.MutableClock;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs {@code scripts/token_bucket.lua} and the lease scripts against a real Redis 7 container.
 * Skipped when Docker is not available. The app clock is passed as ARGV[4], so a fake clock
 * drives time and no test sleeps.
 *
 * @author Anupam
 */
@Testcontainers(disabledWithoutDocker = true)
class TokenBucketScriptRedisTest {

    @Container
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    static StringRedisTemplate template;
    static MutableClock clock = new MutableClock(1_000_000L);
    static RedisCentralBucket bucket;
    static RedisCentralBucket serverClockBucket;

    @BeforeAll
    @SuppressWarnings("rawtypes")
    static void setUp() {
        LettuceConnectionFactory factory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)));
        factory.afterPropertiesSet();
        template = new StringRedisTemplate(factory);

        DefaultRedisScript<List> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource("scripts/token_bucket.lua"));
        script.setResultType(List.class);
        bucket = new RedisCentralBucket(template, script, clock);
        serverClockBucket = new RedisCentralBucket(template, script, null);
    }

    @Test
    void allowsUpToCapacityThenDenies() {
        for (int i = 0; i < 10; i++) {
            assertThat(bucket.take("rl:{k1}:p:bucket", 10, 1, 1).granted()).isEqualTo(1);
        }
        CentralBucket.Grant denied = bucket.take("rl:{k1}:p:bucket", 10, 1, 1);
        assertThat(denied.granted()).isZero();
        assertThat(denied.retryAfterMs()).isEqualTo(1000);
    }

    @Test
    void refillsWithTime() {
        String key = "rl:{k2}:p:bucket";
        bucket.take(key, 10, 1, 10);
        assertThat(bucket.take(key, 10, 1, 1).granted()).isZero();
        clock.advance(3_000);
        assertThat(bucket.take(key, 10, 1, 5).granted()).isEqualTo(3);
    }

    @Test
    void grantsPartialLeases() {
        String key = "rl:{k3}:p:bucket";
        bucket.take(key, 10, 1, 7);
        assertThat(bucket.take(key, 10, 1, 50).granted()).isEqualTo(3);
    }

    @Test
    void neverExceedsCapacityAfterLongIdle() {
        String key = "rl:{k4}:p:bucket";
        bucket.take(key, 10, 1, 1);
        clock.advance(3_600_000);
        assertThat(bucket.take(key, 10, 1, 100).granted()).isEqualTo(10);
    }

    @Test
    void laggingClockDoesNotMintTokens() {
        String key = "rl:{k5}:p:bucket";
        bucket.take(key, 10, 1, 10);
        clock.advance(-5_000);
        assertThat(bucket.take(key, 10, 1, 1).granted()).isZero();
        clock.advance(5_000);
    }

    @Test
    void bucketKeyExpires() {
        String key = "rl:{k6}:p:bucket";
        bucket.take(key, 10, 1, 1);
        Long ttl = template.getExpire(key, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertThat(ttl).isPositive().isLessThanOrEqualTo(20_000L);
    }

    @Test
    void serverClockModeWorksWithoutAppClock() {
        String key = "rl:{k7}:p:bucket";
        assertThat(serverClockBucket.take(key, 3, 1, 3).granted()).isEqualTo(3);
        assertThat(serverClockBucket.take(key, 3, 1, 1).granted()).isZero();
    }

    @Test
    void leaseStoreSpendCreditAndLock() {
        RedisLeaseStore store = new RedisLeaseStore(template);
        String lease = "rl:{k8}:p:lease";
        assertThat(store.spend(lease, 1)).isEqualTo(-1);
        store.credit(lease, 3, 60_000);
        assertThat(store.spend(lease, 1)).isEqualTo(2);
        assertThat(store.spend(lease, 3)).isEqualTo(-1);

        String lock = "rl:{k8}:p:renewing";
        assertThat(store.tryAcquireRenewal(lock, 60_000)).isTrue();
        assertThat(store.tryAcquireRenewal(lock, 60_000)).isFalse();
        store.releaseRenewal(lock);
        assertThat(store.tryAcquireRenewal(lock, 60_000)).isTrue();
    }
}
