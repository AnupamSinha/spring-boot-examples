package com.anupam.clickhouse.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.clickhouse.event.Event;
import com.anupam.clickhouse.event.EventSink;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Unit tests for the batching writer. No database, no real time: a fake clock and a fake sink. */
class BatchingEventWriterTest {

    private final AtomicLong nanos = new AtomicLong(1_000_000_000L);
    private final FakeSink sink = new FakeSink();
    private final AtomicInteger signals = new AtomicInteger();
    private final List<List<Event>> deadLetters = new ArrayList<>();

    private static Event event(long userId) {
        return new Event(UUID.randomUUID(), "purchase", userId, "s", "US", "web", BigDecimal.ONE, 1,
                Instant.parse("2024-01-01T00:00:00Z"));
    }

    private static BatchWriterConfig config(int batchSize, int maxBuffered, BackpressurePolicy policy,
                                            Duration blockTimeout, int maxAttempts) {
        return new BatchWriterConfig(batchSize, maxBuffered, Duration.ofSeconds(5), policy, blockTimeout,
                maxAttempts, Duration.ofSeconds(1), Duration.ofSeconds(4));
    }

    private BatchingEventWriter writer(BatchWriterConfig config) {
        return new BatchingEventWriter(sink, config, nanos::get, signals::incrementAndGet, deadLetters::add);
    }

    private BatchingEventWriter defaultWriter() {
        return writer(config(3, 10, BackpressurePolicy.REJECT, Duration.ZERO, 5));
    }

    private void advance(Duration d) {
        nanos.addAndGet(d.toNanos());
    }

    @Test
    void offerNeverCallsTheSinkAndSignalsWhenABatchIsReady() {
        BatchingEventWriter w = defaultWriter();
        w.offer(event(1));
        w.offer(event(2));
        assertThat(signals).hasValue(0);
        w.offer(event(3));

        assertThat(signals).hasValue(1);
        assertThat(sink.batches).isEmpty();
        assertThat(w.bufferedCount()).isEqualTo(3);
    }

    @Test
    void flushesBySizeInOrderAndKeepsTheRemainderBuffered() {
        BatchingEventWriter w = defaultWriter();
        for (long i = 1; i <= 7; i++) {
            w.offer(event(i));
        }

        int written = w.flushDue();

        assertThat(written).isEqualTo(6);
        assertThat(sink.batches).hasSize(2);
        assertThat(userIds(sink.batches.get(0))).containsExactly(1L, 2L, 3L);
        assertThat(userIds(sink.batches.get(1))).containsExactly(4L, 5L, 6L);
        assertThat(w.bufferedCount()).isEqualTo(1);
    }

    @Test
    void partialBatchWaitsForTheIntervalThenFlushes() {
        BatchingEventWriter w = defaultWriter();
        w.offer(event(1));
        w.offer(event(2));

        advance(Duration.ofMillis(4_999));
        assertThat(w.flushDue()).isZero();
        assertThat(sink.batches).isEmpty();

        advance(Duration.ofMillis(1));
        assertThat(w.flushDue()).isEqualTo(2);
        assertThat(sink.batches).hasSize(1);
        assertThat(w.bufferedCount()).isZero();
    }

    @Test
    void flushDueOnAnEmptyBufferDoesNothing() {
        BatchingEventWriter w = defaultWriter();
        advance(Duration.ofHours(1));
        assertThat(w.flushDue()).isZero();
        assertThat(sink.calls).isZero();
    }

    @Test
    void intervalClockRestartsForEventsLeftAfterAFlush() {
        BatchingEventWriter w = defaultWriter();
        for (long i = 1; i <= 4; i++) {
            w.offer(event(i));
        }
        assertThat(w.flushDue()).isEqualTo(3);

        advance(Duration.ofSeconds(4));
        assertThat(w.flushDue()).isZero();
        advance(Duration.ofSeconds(1));
        assertThat(w.flushDue()).isEqualTo(1);
    }

    @Test
    void closeFlushesEverythingAndRejectsLaterEvents() {
        BatchingEventWriter w = defaultWriter();
        for (long i = 1; i <= 5; i++) {
            w.offer(event(i));
        }

        w.close();

        assertThat(sink.allUserIds()).containsExactly(1L, 2L, 3L, 4L, 5L);
        assertThat(w.bufferedCount()).isZero();
        assertThatThrownBy(() -> w.offer(event(6))).isInstanceOf(WriterClosedException.class);
    }

    @Test
    void closeIgnoresRetryBackoff() {
        BatchingEventWriter w = defaultWriter();
        w.offer(event(1));
        sink.failNext(1);
        advance(Duration.ofSeconds(5));
        assertThat(w.flushDue()).isZero();

        assertThat(w.drain()).isZero();

        assertThat(sink.allUserIds()).containsExactly(1L);
    }

    @Test
    void closeWithAFailingSinkReportsWhatIsLeftInsteadOfLoopingForever() {
        BatchingEventWriter w = defaultWriter();
        for (long i = 1; i <= 4; i++) {
            w.offer(event(i));
        }
        sink.failNext(Integer.MAX_VALUE);

        assertThat(w.drain()).isEqualTo(4);
        assertThat(sink.calls).isEqualTo(1);
    }

    @Test
    void rejectPolicyThrowsWhenFullAndKeepsTheBufferIntact() {
        BatchingEventWriter w = writer(config(3, 3, BackpressurePolicy.REJECT, Duration.ZERO, 5));
        for (long i = 1; i <= 3; i++) {
            w.offer(event(i));
        }

        assertThatThrownBy(() -> w.offer(event(4))).isInstanceOf(BufferFullException.class);

        assertThat(w.bufferedCount()).isEqualTo(3);
        assertThat(w.stats().rejected()).isEqualTo(1);
    }

    @Test
    void spaceFreedByAFlushAllowsOffersAgain() {
        BatchingEventWriter w = writer(config(3, 3, BackpressurePolicy.REJECT, Duration.ZERO, 5));
        for (long i = 1; i <= 3; i++) {
            w.offer(event(i));
        }
        w.flushDue();

        w.offer(event(4));

        assertThat(w.bufferedCount()).isEqualTo(1);
    }

    @Test
    void blockPolicyGivesUpAfterTheTimeout() {
        BatchingEventWriter w = writer(config(2, 2, BackpressurePolicy.BLOCK, Duration.ofMillis(50), 5));
        w.offer(event(1));
        w.offer(event(2));

        assertThatThrownBy(() -> w.offer(event(3))).isInstanceOf(BufferFullException.class);
        assertThat(w.stats().rejected()).isEqualTo(1);
    }

    @Test
    void blockPolicyReleasesTheProducerOnceAFlushMakesRoom() throws Exception {
        BatchingEventWriter w = writer(config(2, 2, BackpressurePolicy.BLOCK, Duration.ofSeconds(10), 5));
        w.offer(event(1));
        w.offer(event(2));

        Thread[] producer = new Thread[1];
        CompletableFuture<Void> offered = new CompletableFuture<>();
        producer[0] = new Thread(() -> {
            try {
                w.offer(event(3));
                offered.complete(null);
            } catch (RuntimeException e) {
                offered.completeExceptionally(e);
            }
        });
        producer[0].start();
        waitUntilWaiting(producer[0]);
        assertThat(offered).isNotDone();

        w.flushDue();

        offered.get(5, TimeUnit.SECONDS);
        assertThat(w.bufferedCount()).isEqualTo(1);
    }

    @Test
    void blockedProducerIsReleasedWithAnErrorWhenTheWriterCloses() throws Exception {
        BatchingEventWriter w = writer(config(2, 2, BackpressurePolicy.BLOCK, Duration.ofSeconds(10), 5));
        w.offer(event(1));
        w.offer(event(2));
        sink.failNext(Integer.MAX_VALUE);

        CompletableFuture<Void> offered = new CompletableFuture<>();
        Thread producer = new Thread(() -> {
            try {
                w.offer(event(3));
                offered.complete(null);
            } catch (RuntimeException e) {
                offered.completeExceptionally(e);
            }
        });
        producer.start();
        waitUntilWaiting(producer);

        w.close();

        assertThatThrownBy(() -> offered.get(5, TimeUnit.SECONDS))
                .hasCauseInstanceOf(WriterClosedException.class);
    }

    @Test
    void failedBatchStaysBufferedAndIsRetriedAfterBackoffWithoutReordering() {
        BatchingEventWriter w = defaultWriter();
        for (long i = 1; i <= 3; i++) {
            w.offer(event(i));
        }
        sink.failNext(1);

        assertThat(w.flushDue()).isZero();
        assertThat(w.bufferedCount()).isEqualTo(3);
        assertThat(w.stats().failedAttempts()).isEqualTo(1);

        w.offer(event(4));
        advance(Duration.ofMillis(999));
        assertThat(w.flushDue()).isZero();
        assertThat(sink.calls).isEqualTo(1);

        advance(Duration.ofMillis(1));
        assertThat(w.flushDue()).isEqualTo(3);
        assertThat(userIds(sink.batches.get(0))).containsExactly(1L, 2L, 3L);
        assertThat(w.bufferedCount()).isEqualTo(1);
        assertThat(w.stats().written()).isEqualTo(3);
    }

    @Test
    void backoffDoublesAfterEachFailureUpToTheMaximum() {
        BatchingEventWriter w = writer(config(1, 10, BackpressurePolicy.REJECT, Duration.ZERO, 10));
        w.offer(event(1));
        sink.failNext(4);

        w.flushDue();
        advance(Duration.ofSeconds(1));
        w.flushDue();
        assertThat(sink.calls).isEqualTo(2);

        advance(Duration.ofMillis(1_999));
        w.flushDue();
        assertThat(sink.calls).isEqualTo(2);
        advance(Duration.ofMillis(1));
        w.flushDue();
        assertThat(sink.calls).isEqualTo(3);

        advance(Duration.ofSeconds(4));
        w.flushDue();
        assertThat(sink.calls).isEqualTo(4);

        advance(Duration.ofMillis(3_999));
        w.flushDue();
        assertThat(sink.calls).isEqualTo(4);
        advance(Duration.ofMillis(1));
        assertThat(w.flushDue()).isEqualTo(1);
    }

    @Test
    void poisonBatchIsDroppedAfterMaxAttemptsAndLaterBatchesStillFlow() {
        BatchingEventWriter w = writer(config(2, 10, BackpressurePolicy.REJECT, Duration.ZERO, 3));
        w.offer(event(1));
        w.offer(event(2));
        w.offer(event(3));
        w.offer(event(4));
        sink.failNext(3);

        for (int i = 0; i < 3; i++) {
            advance(Duration.ofSeconds(10));
            w.flushDue();
        }

        assertThat(deadLetters).hasSize(1);
        assertThat(userIds(deadLetters.get(0))).containsExactly(1L, 2L);
        assertThat(w.stats().droppedEvents()).isEqualTo(2);
        advance(Duration.ofSeconds(10));
        w.flushDue();
        assertThat(sink.allUserIds()).containsExactly(3L, 4L);
        assertThat(w.bufferedCount()).isZero();
    }

    @Test
    void successResetsTheFailureCount() {
        BatchingEventWriter w = writer(config(1, 10, BackpressurePolicy.REJECT, Duration.ZERO, 2));
        w.offer(event(1));
        sink.failNext(1);
        w.flushDue();
        advance(Duration.ofSeconds(10));
        assertThat(w.flushDue()).isEqualTo(1);

        w.offer(event(2));
        sink.failNext(1);
        w.flushDue();
        advance(Duration.ofSeconds(10));
        assertThat(w.flushDue()).isEqualTo(1);

        assertThat(deadLetters).isEmpty();
        assertThat(w.stats().written()).isEqualTo(2);
    }

    @Test
    void configRejectsInvalidValues() {
        assertThatThrownBy(() -> config(0, 10, BackpressurePolicy.REJECT, Duration.ZERO, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> config(5, 4, BackpressurePolicy.REJECT, Duration.ZERO, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> config(5, 10, BackpressurePolicy.REJECT, Duration.ZERO, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(BatchWriterConfig.defaults().batchSize()).isEqualTo(5_000);
    }

    private static void waitUntilWaiting(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (thread.getState() != Thread.State.TIMED_WAITING && thread.getState() != Thread.State.WAITING) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("producer never blocked, state " + thread.getState());
            }
            Thread.sleep(5);
        }
    }

    private static List<Long> userIds(List<Event> events) {
        return events.stream().map(Event::userId).toList();
    }

    /** Records batches and fails a programmable number of calls. */
    private static final class FakeSink implements EventSink {
        final List<List<Event>> batches = new ArrayList<>();
        int calls;
        private int failuresLeft;

        void failNext(int count) {
            failuresLeft = count;
        }

        @Override
        public void writeBatch(List<Event> batch) throws Exception {
            calls++;
            if (failuresLeft > 0) {
                failuresLeft--;
                throw new Exception("simulated ClickHouse failure");
            }
            batches.add(List.copyOf(batch));
        }

        List<Long> allUserIds() {
            return batches.stream().flatMap(List::stream).map(Event::userId).toList();
        }
    }
}
