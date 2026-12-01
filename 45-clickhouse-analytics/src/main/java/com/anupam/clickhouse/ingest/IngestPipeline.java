package com.anupam.clickhouse.ingest;

import com.anupam.clickhouse.event.Event;
import com.anupam.clickhouse.event.EventSink;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Owns a {@link BatchingEventWriter} and the single background thread that flushes it.
 *
 * <p>The thread calls {@link BatchingEventWriter#flushDue()} every {@code tick} (interval trigger)
 * and whenever the writer signals a full batch (size trigger). On {@link #close()} the thread is
 * stopped first, then the writer is drained, so no event is accepted after the final flush starts.
 */
public final class IngestPipeline implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(IngestPipeline.class);

    private final BatchingEventWriter writer;
    private final ScheduledExecutorService executor;
    private final AtomicBoolean flushQueued = new AtomicBoolean();

    /**
     * Creates and starts the pipeline.
     *
     * @param sink   receives the batches
     * @param config writer settings
     * @param tick   how often to check whether the interval trigger is due
     */
    public IngestPipeline(EventSink sink, BatchWriterConfig config, Duration tick) {
        this.writer = new BatchingEventWriter(sink, config, System::nanoTime, this::signalBatchReady,
                IngestPipeline::logDeadLetter);
        this.executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "clickhouse-batch-flusher");
            thread.setDaemon(true);
            return thread;
        });
        long tickMillis = Math.max(1, tick.toMillis());
        executor.scheduleWithFixedDelay(this::flushQuietly, tickMillis, tickMillis, TimeUnit.MILLISECONDS);
    }

    /** The writer that callers offer events to. */
    public BatchingEventWriter writer() {
        return writer;
    }

    private void signalBatchReady() {
        if (flushQueued.compareAndSet(false, true)) {
            try {
                executor.execute(() -> {
                    flushQueued.set(false);
                    flushQuietly();
                });
            } catch (RejectedExecutionException e) {
                flushQueued.set(false);
            }
        }
    }

    private void flushQuietly() {
        try {
            writer.flushDue();
        } catch (RuntimeException e) {
            log.error("Unexpected error while flushing events", e);
        }
    }

    private static void logDeadLetter(List<Event> batch) {
        log.error("Dead-lettered {} events (first event id {})", batch.size(), batch.get(0).eventId());
    }

    /** Stops the flush thread, then drains the writer. */
    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
        writer.close();
    }
}
