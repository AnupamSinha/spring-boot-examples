package com.anupam.redisstreams.redis;

import com.anupam.redisstreams.core.ClaimPolicy;
import com.anupam.redisstreams.core.InMemoryProcessedStore;
import com.anupam.redisstreams.core.OrderEventCodec;
import com.anupam.redisstreams.core.PendingEntry;
import com.anupam.redisstreams.core.PendingRecovery;
import com.anupam.redisstreams.core.RetryPolicy;
import com.anupam.redisstreams.core.StreamEntry;
import com.anupam.redisstreams.core.StreamMessageHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs XADD, XGROUP CREATE, XREADGROUP, XACK, XPENDING and XCLAIM through {@link RedisStreamOps}
 * against a real Redis 7 container. Skipped when Docker is not available.
 *
 * @author Anupam
 */
@Testcontainers(disabledWithoutDocker = true)
class RedisStreamsRedisTest {

    @Container
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    static StringRedisTemplate template;
    static RedisStreamOps ops;

    @BeforeAll
    static void setUp() {
        LettuceConnectionFactory factory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)));
        factory.afterPropertiesSet();
        template = new StringRedisTemplate(factory);
        template.afterPropertiesSet();
        ops = new RedisStreamOps(template);
    }

    static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    @Test
    void createGroupCreatesStreamAndToleratesBusyGroup() {
        String stream = unique("s");
        assertThat(ops.createGroupIfAbsent(stream, "g")).isTrue();
        assertThat(ops.createGroupIfAbsent(stream, "g")).isFalse();
        assertThat(ops.length(stream)).isZero();
    }

    @Test
    void addReadGroupPendingAndAck() {
        String stream = unique("s");
        ops.createGroupIfAbsent(stream, "g");
        String id1 = ops.add(stream, Map.of("k", "1"), 1000L);
        String id2 = ops.add(stream, Map.of("k", "2"), 1000L);
        assertThat(ops.length(stream)).isEqualTo(2);

        List<StreamEntry> read = ops.readNew(stream, "g", "c1", 10);

        assertThat(read).extracting(StreamEntry::id).containsExactly(id1, id2);
        assertThat(read.get(0).fields()).containsEntry("k", "1");
        assertThat(ops.pendingSummary(stream, "g").total()).isEqualTo(2);
        assertThat(ops.pendingSummary(stream, "g").perConsumer()).containsEntry("c1", 2L);
        assertThat(ops.pendingEntry(stream, "g", id1).orElseThrow().deliveryCount()).isEqualTo(1);

        assertThat(ops.ack(stream, "g", id1)).isEqualTo(1);

        assertThat(ops.pendingSummary(stream, "g").total()).isEqualTo(1);
        assertThat(ops.pendingEntry(stream, "g", id1)).isEmpty();
        assertThat(ops.readNew(stream, "g", "c1", 10)).isEmpty();
    }

    @Test
    void claimTransfersOwnershipAndCountsDelivery() throws Exception {
        String stream = unique("s");
        ops.createGroupIfAbsent(stream, "g");
        String id = ops.add(stream, Map.of("k", "1"), null);
        ops.readNew(stream, "g", "dead", 10);

        assertThat(ops.claim(stream, "g", "rescuer", 60_000, List.of(id))).isEmpty(); // not idle long enough

        Thread.sleep(150);
        List<StreamEntry> claimed = ops.claim(stream, "g", "rescuer", 100, List.of(id));

        assertThat(claimed).extracting(StreamEntry::id).containsExactly(id);
        PendingEntry row = ops.pendingEntry(stream, "g", id).orElseThrow();
        assertThat(row.consumer()).isEqualTo("rescuer");
        assertThat(row.deliveryCount()).isEqualTo(2);
        assertThat(ops.pendingDetails(stream, "g", 10)).hasSize(1);
    }

    @Test
    void recoveryDeadLettersPoisonMessageAgainstRealRedis() throws Exception {
        String stream = unique("s");
        String dlq = stream + ".DLQ";
        ops.createGroupIfAbsent(stream, "g");
        OrderEventCodec codec = new OrderEventCodec(new ObjectMapper().findAndRegisterModules());
        StreamMessageHandler handler = new StreamMessageHandler(ops, codec,
                event -> {
                    throw new IllegalStateException("always fails");
                },
                new InMemoryProcessedStore(), new RetryPolicy(2), stream, "g", dlq);
        PendingRecovery recovery = new PendingRecovery(ops, new ClaimPolicy(100, 10), handler, stream, "g", "rescuer");

        String id = ops.add(stream, Map.of("payload",
                "{\"orderId\":\"POISON\",\"customerId\":\"c\",\"totalAmount\":1,\"items\":[],\"status\":\"CREATED\"}"), null);
        StreamEntry first = ops.readNew(stream, "g", "c1", 1).get(0);
        handler.handle(first); // delivery 1, stays pending

        Thread.sleep(150);
        recovery.recover(); // XCLAIM makes delivery 2, handler dead-letters

        assertThat(ops.pendingSummary(stream, "g").total()).isZero();
        assertThat(ops.length(dlq)).isEqualTo(1);
        assertThat(ops.range(dlq, 5).get(0).fields()).containsEntry("originalStreamId", id);
    }
}
