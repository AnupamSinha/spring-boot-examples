package com.anupam.taskqueue.redis;

import com.anupam.taskqueue.core.MutableClock;
import com.anupam.taskqueue.core.TaskBroker;
import com.anupam.taskqueue.core.TaskBrokerContract;
import com.anupam.taskqueue.core.TaskCodec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;

/**
 * Runs the broker contract (all Lua scripts and list/zset/hash operations) against a real Redis 7
 * container. Skipped when Docker is not available. The fake clock is passed to the scripts, so no
 * test sleeps.
 *
 * @author Anupam
 */
@Testcontainers(disabledWithoutDocker = true)
class RedisTaskBrokerTest extends TaskBrokerContract {

    @Container
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    static StringRedisTemplate template;

    @BeforeAll
    static void connect() {
        LettuceConnectionFactory factory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)));
        factory.afterPropertiesSet();
        template = new StringRedisTemplate(factory);
        template.afterPropertiesSet();
    }

    @BeforeEach
    void flush() {
        template.execute(connection -> {
            connection.serverCommands().flushAll();
            return null;
        }, true);
    }

    @Override
    protected TaskBroker createBroker(MutableClock clock) {
        return new RedisTaskBroker(template, new TaskCodec(), clock, Duration.ofHours(24), "{tq}");
    }
}
