package com.anupam.redisstreams.core;

import com.anupam.redisstreams.model.OrderEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ack, pending, claim, retry, dead-letter and idempotency behaviour against the in-memory fake.
 * No Redis or Docker involved, so these tests say nothing about Redis' own behaviour.
 *
 * @author Anupam
 */
class StreamHandlingTest {

    static final String STREAM = "orders";
    static final String DLQ = "orders.DLQ";
    static final String GROUP = "g";
    static final long MIN_IDLE_MS = 30_000;

    MutableClock clock;
    InMemoryStreamOps ops;
    OrderEventCodec codec;
    InMemoryProcessedStore processed;
    List<String> processedOrders;
    AtomicInteger failuresLeft;
    StreamMessageHandler handler;
    PendingRecovery recovery;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        ops = new InMemoryStreamOps(clock);
        codec = new OrderEventCodec(new ObjectMapper().findAndRegisterModules());
        processed = new InMemoryProcessedStore();
        processedOrders = new ArrayList<>();
        failuresLeft = new AtomicInteger(0);
        ops.createGroupIfAbsent(STREAM, GROUP);
        OrderProcessor processor = event -> {
            if ("POISON".equals(event.orderId()) || failuresLeft.getAndDecrement() > 0) {
                throw new IllegalStateException("boom " + event.orderId());
            }
            processedOrders.add(event.orderId());
        };
        handler = new StreamMessageHandler(ops, codec, processor, processed, new RetryPolicy(3),
                STREAM, GROUP, DLQ);
        recovery = new PendingRecovery(ops, new ClaimPolicy(MIN_IDLE_MS, 50), handler, STREAM, GROUP, "recoverer");
    }

    String publish(String orderId) {
        OrderEvent e = new OrderEvent(orderId, "c1", new BigDecimal("10.00"), List.of(), "CREATED", Instant.now());
        return ops.add(STREAM, codec.encode(e), 1000L);
    }

    @Test
    void readEntersPendingListAndAckRemovesIt() {
        publish("A");
        publish("B");

        List<StreamEntry> read = ops.readNew(STREAM, GROUP, "c1", 10);

        assertThat(read).hasSize(2);
        assertThat(ops.pendingSummary(STREAM, GROUP).total()).isEqualTo(2);
        assertThat(ops.pendingSummary(STREAM, GROUP).perConsumer()).containsEntry("c1", 2L);

        assertThat(handler.handle(read.get(0))).isEqualTo(HandleResult.PROCESSED);

        assertThat(ops.pendingSummary(STREAM, GROUP).total()).isEqualTo(1);
        assertThat(ops.pendingEntry(STREAM, GROUP, read.get(0).id())).isEmpty();
        assertThat(ops.pendingEntry(STREAM, GROUP, read.get(1).id())).isPresent();
        assertThat(ops.readNew(STREAM, GROUP, "c1", 10)).isEmpty();
    }

    @Test
    void failedMessageStaysPendingAndIsNotAcknowledged() {
        publish("POISON");
        StreamEntry entry = ops.readNew(STREAM, GROUP, "c1", 1).get(0);

        assertThat(handler.handle(entry)).isEqualTo(HandleResult.RETRY_LATER);

        assertThat(ops.pendingEntry(STREAM, GROUP, entry.id()).orElseThrow().deliveryCount()).isEqualTo(1);
        assertThat(ops.length(DLQ)).isZero();
    }

    @Test
    void claimOnlyTakesEntriesIdleLongEnough() {
        publish("POISON");
        StreamEntry entry = ops.readNew(STREAM, GROUP, "dead-consumer", 1).get(0);

        clock.advance(Duration.ofMillis(MIN_IDLE_MS - 1));
        assertThat(ops.claim(STREAM, GROUP, "other", MIN_IDLE_MS, List.of(entry.id()))).isEmpty();
        assertThat(recovery.recover()).isZero();

        clock.advance(Duration.ofMillis(1));
        List<StreamEntry> claimed = ops.claim(STREAM, GROUP, "other", MIN_IDLE_MS, List.of(entry.id()));

        assertThat(claimed).extracting(StreamEntry::id).containsExactly(entry.id());
        PendingEntry row = ops.pendingEntry(STREAM, GROUP, entry.id()).orElseThrow();
        assertThat(row.consumer()).isEqualTo("other");
        assertThat(row.deliveryCount()).isEqualTo(2);
        assertThat(row.idleMs()).isZero();
    }

    @Test
    void recoveryReprocessesAndAcknowledgesEntryOfCrashedConsumer() {
        publish("A");
        ops.readNew(STREAM, GROUP, "crashed", 1); // read, never handled

        clock.advance(Duration.ofSeconds(31));
        int claimed = recovery.recover();

        assertThat(claimed).isEqualTo(1);
        assertThat(processedOrders).containsExactly("A");
        assertThat(ops.pendingSummary(STREAM, GROUP).total()).isZero();
    }

    @Test
    void retriesThenMovesToDeadLetterStreamAfterMaxAttempts() {
        String id = publish("POISON");
        StreamEntry entry = ops.readNew(STREAM, GROUP, "c1", 1).get(0);

        assertThat(handler.handle(entry)).isEqualTo(HandleResult.RETRY_LATER); // delivery 1

        clock.advance(Duration.ofSeconds(31));
        assertThat(recovery.recover()).isEqualTo(1); // delivery 2, still pending
        assertThat(ops.pendingEntry(STREAM, GROUP, id).orElseThrow().deliveryCount()).isEqualTo(2);
        assertThat(ops.length(DLQ)).isZero();

        clock.advance(Duration.ofSeconds(31));
        assertThat(recovery.recover()).isEqualTo(1); // delivery 3, dead-lettered

        assertThat(ops.pendingSummary(STREAM, GROUP).total()).isZero();
        assertThat(ops.length(DLQ)).isEqualTo(1);
        StreamEntry dead = ops.range(DLQ, 10).get(0);
        assertThat(dead.fields())
                .containsEntry("originalStreamId", id)
                .containsEntry("orderId", "POISON")
                .containsKey("payload")
                .containsKey("failedAt");
        assertThat(dead.fields().get("error")).contains("IllegalStateException").contains("boom POISON");
        assertThat(processedOrders).isEmpty();
    }

    @Test
    void messageThatSucceedsOnRetryIsAcknowledgedAndNotDeadLettered() {
        failuresLeft.set(1);
        publish("FLAKY");
        StreamEntry entry = ops.readNew(STREAM, GROUP, "c1", 1).get(0);

        assertThat(handler.handle(entry)).isEqualTo(HandleResult.RETRY_LATER);
        clock.advance(Duration.ofSeconds(31));
        recovery.recover();

        assertThat(processedOrders).containsExactly("FLAKY");
        assertThat(ops.pendingSummary(STREAM, GROUP).total()).isZero();
        assertThat(ops.length(DLQ)).isZero();
    }

    @Test
    void malformedPayloadGoesStraightToDeadLetterStream() {
        String id = ops.add(STREAM, Map.of("payload", "{not json"), null);
        StreamEntry entry = ops.readNew(STREAM, GROUP, "c1", 1).get(0);

        assertThat(handler.handle(entry)).isEqualTo(HandleResult.DEAD_LETTERED);

        assertThat(ops.pendingSummary(STREAM, GROUP).total()).isZero();
        assertThat(ops.range(DLQ, 10)).hasSize(1);
        assertThat(ops.range(DLQ, 10).get(0).fields()).containsEntry("originalStreamId", id);
        assertThat(ops.range(DLQ, 10).get(0).fields().get("error")).contains("MalformedEventException");
    }

    @Test
    void duplicateDeliveryIsAcknowledgedWithoutProcessingTwice() {
        publish("DUP");
        publish("DUP");
        List<StreamEntry> read = ops.readNew(STREAM, GROUP, "c1", 10);

        assertThat(handler.handle(read.get(0))).isEqualTo(HandleResult.PROCESSED);
        assertThat(handler.handle(read.get(1))).isEqualTo(HandleResult.DUPLICATE);

        assertThat(processedOrders).containsExactly("DUP");
        assertThat(ops.pendingSummary(STREAM, GROUP).total()).isZero();
    }

    @Test
    void redeliveryAfterCrashBeforeAckIsAcknowledgedAsDuplicate() {
        publish("A");
        StreamEntry entry = ops.readNew(STREAM, GROUP, "c1", 1).get(0);
        processed.markProcessed("A"); // processed, but the consumer died before XACK

        clock.advance(Duration.ofSeconds(31));
        recovery.recover();

        assertThat(processedOrders).isEmpty();
        assertThat(ops.pendingEntry(STREAM, GROUP, entry.id())).isEmpty();
    }

    @Test
    void createGroupToleratesExistingGroup() {
        assertThat(ops.createGroupIfAbsent("other", "g")).isTrue();
        assertThat(ops.createGroupIfAbsent("other", "g")).isFalse();
    }

    @Test
    void addTrimsToMaxLength() {
        for (int i = 0; i < 10; i++) {
            ops.add("trimmed", Map.of("i", String.valueOf(i)), 3L);
        }
        assertThat(ops.length("trimmed")).isEqualTo(3);
    }

    @Test
    void policiesValidateTheirSettings() {
        assertThatThrownBy(() -> new RetryPolicy(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClaimPolicy(-1, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClaimPolicy(0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new RetryPolicy(3).isExhausted(2)).isFalse();
        assertThat(new RetryPolicy(3).isExhausted(3)).isTrue();
    }

    @Test
    void claimPolicySelectsIdleEntriesUpToBatchSize() {
        List<PendingEntry> pending = List.of(
                new PendingEntry("1-0", "a", 10_000, 1),
                new PendingEntry("2-0", "a", 40_000, 1),
                new PendingEntry("3-0", "a", 50_000, 1),
                new PendingEntry("4-0", "a", 60_000, 1));

        assertThat(new ClaimPolicy(30_000, 2).select(pending)).containsExactly("2-0", "3-0");
    }
}
