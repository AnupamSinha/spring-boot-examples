package com.anupam.redisstreams;

import com.anupam.redisstreams.core.ProcessedStore;
import com.anupam.redisstreams.core.StreamOps;
import com.anupam.redisstreams.model.OrderEvent;
import com.anupam.redisstreams.web.OrderProducer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Starts the whole application against a real Redis 7 container: the listener container consumes,
 * acknowledges, and the recovery job dead-letters a poison message. Skipped when Docker is not available.
 *
 * @author Anupam
 */
@SpringBootTest(properties = {
        "app.redis.stream.max-attempts=2",
        "app.redis.stream.claim-min-idle=200ms",
        "app.redis.stream.recovery-interval=PT0.3S"})
@Testcontainers(disabledWithoutDocker = true)
class RedisStreamsApplicationRedisTest {

    @Container
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired
    OrderProducer producer;
    @Autowired
    StreamOps ops;
    @Autowired
    ProcessedStore processedStore;

    static OrderEvent event(String orderId) {
        return new OrderEvent(orderId, "c1", new BigDecimal("5.00"), List.of(), "CREATED", Instant.now());
    }

    @Test
    void consumesAcknowledgesAndDeadLetters() {
        producer.publish(event("GOOD-1"));
        producer.publish(event("POISON"));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(processedStore.isProcessed("GOOD-1")).isTrue();
            assertThat(ops.length("orders-stream.DLQ")).isEqualTo(1);
            assertThat(ops.pendingSummary("orders-stream", "order-consumers").total()).isZero();
        });
    }
}
