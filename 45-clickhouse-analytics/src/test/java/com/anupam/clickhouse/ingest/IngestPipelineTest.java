package com.anupam.clickhouse.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.clickhouse.event.Event;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** Runs the real flush thread against a fake sink to check the size trigger and the shutdown drain. */
class IngestPipelineTest {

    private static Event event(long userId) {
        return new Event(UUID.randomUUID(), "purchase", userId, "", "US", "web", BigDecimal.ONE, 1, Instant.now());
    }

    @Test
    void fullBatchIsWrittenByTheBackgroundThreadAndTheRestOnClose() throws Exception {
        List<List<Event>> batches = new CopyOnWriteArrayList<>();
        CountDownLatch firstBatch = new CountDownLatch(1);
        BatchWriterConfig config = new BatchWriterConfig(3, 100, Duration.ofHours(1), BackpressurePolicy.REJECT,
                Duration.ZERO, 3, Duration.ofSeconds(1), Duration.ofSeconds(1));
        IngestPipeline pipeline = new IngestPipeline(batch -> {
            batches.add(List.copyOf(batch));
            firstBatch.countDown();
        }, config, Duration.ofHours(1));

        BatchingEventWriter writer = pipeline.writer();
        for (long i = 1; i <= 4; i++) {
            writer.offer(event(i));
        }

        assertThat(firstBatch.await(5, TimeUnit.SECONDS)).as("size trigger flushed in the background").isTrue();
        assertThat(batches.get(0)).hasSize(3);

        pipeline.close();

        assertThat(batches).hasSize(2);
        assertThat(batches.get(1)).extracting(Event::userId).containsExactly(4L);
        assertThat(writer.bufferedCount()).isZero();
    }
}
