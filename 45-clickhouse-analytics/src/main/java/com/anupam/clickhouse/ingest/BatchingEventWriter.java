package com.anupam.clickhouse.ingest;

import com.anupam.clickhouse.event.Event;
import com.anupam.clickhouse.event.EventSink;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Bounded in-memory buffer that groups events into batches for ClickHouse.
 *
 * <p>ClickHouse creates a data part per insert, so many tiny inserts overload background merges.
 * This writer accepts events cheaply and hands them to an {@link EventSink} in batches.
 *
 * <ul>
 *   <li><b>Size trigger:</b> when the buffer holds {@code batchSize} events the {@code flushSignal}
 *       runs, so the owner can schedule {@link #flushDue()} on its own thread. {@link #offer} never
 *       calls the sink itself.</li>
 *   <li><b>Interval trigger:</b> {@link #flushDue()} also flushes once the oldest buffered event has
 *       waited {@code flushInterval}. Call it periodically.</li>
 *   <li><b>Backpressure:</b> the buffer never holds more than {@code maxBuffered} events. When full,
 *       {@link #offer} rejects or blocks, depending on the policy.</li>
 *   <li><b>Failures:</b> a batch stays in the buffer until the sink accepts it, so order is kept and
 *       the bound still holds. After a failure the next attempt waits with exponential backoff. After
 *       {@code maxBatchAttempts} consecutive failures the batch is dropped and passed to the
 *       dead-letter callback, so one poison batch cannot block the writer forever.</li>
 *   <li><b>Shutdown:</b> {@link #close()} rejects new events and makes one attempt per remaining
 *       batch. Events that still cannot be written are reported, not retried.</li>
 * </ul>
 *
 * <p>Delivery is at-least-once: if the sink throws after ClickHouse already stored the batch (for
 * example a read timeout), the retry writes it again.
 *
 * <p>The clock is injected as a {@link LongSupplier} of nanoseconds so tests can control time.
 */
public final class BatchingEventWriter implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(BatchingEventWriter.class);

    private final EventSink sink;
    private final BatchWriterConfig config;
    private final LongSupplier nanoClock;
    private final Runnable flushSignal;
    private final Consumer<List<Event>> deadLetter;

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notFull = lock.newCondition();
    private final ArrayDeque<Event> buffer = new ArrayDeque<>();
    private boolean closed;
    private long oldestNanos;

    private final ReentrantLock flushLock = new ReentrantLock();
    private int consecutiveFailures;
    private long retryNotBeforeNanos;

    private final AtomicLong written = new AtomicLong();
    private final AtomicLong rejected = new AtomicLong();
    private final AtomicLong failedAttempts = new AtomicLong();
    private final AtomicLong droppedEvents = new AtomicLong();

    /**
     * Creates a writer.
     *
     * @param sink        receives the batches
     * @param config      sizes, intervals and policies
     * @param nanoClock   monotonic clock in nanoseconds, for example {@code System::nanoTime}
     * @param flushSignal called (outside any lock) when the buffer reaches {@code batchSize}
     * @param deadLetter  receives batches that were dropped after too many failures
     */
    public BatchingEventWriter(EventSink sink, BatchWriterConfig config, LongSupplier nanoClock,
                               Runnable flushSignal, Consumer<List<Event>> deadLetter) {
        this.sink = Objects.requireNonNull(sink, "sink");
        this.config = Objects.requireNonNull(config, "config");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
        this.flushSignal = Objects.requireNonNull(flushSignal, "flushSignal");
        this.deadLetter = Objects.requireNonNull(deadLetter, "deadLetter");
    }

    /**
     * Adds an event to the buffer.
     *
     * @throws BufferFullException   if the buffer is full and the policy rejects, or the block timeout expired
     * @throws WriterClosedException if the writer is closing or closed
     */
    public void offer(Event event) {
        Objects.requireNonNull(event, "event");
        boolean batchReady;
        lock.lock();
        try {
            ensureOpen();
            if (buffer.size() >= config.maxBuffered()) {
                waitForSpace();
            }
            if (buffer.isEmpty()) {
                oldestNanos = nanoClock.getAsLong();
            }
            buffer.addLast(event);
            batchReady = buffer.size() >= config.batchSize();
        } finally {
            lock.unlock();
        }
        if (batchReady) {
            flushSignal.run();
        }
    }

    private void waitForSpace() {
        if (config.backpressure() == BackpressurePolicy.REJECT) {
            rejected.incrementAndGet();
            throw new BufferFullException("Event buffer is full (" + config.maxBuffered() + ")");
        }
        long remaining = config.blockTimeout().toNanos();
        try {
            while (buffer.size() >= config.maxBuffered() && !closed) {
                if (remaining <= 0) {
                    rejected.incrementAndGet();
                    throw new BufferFullException("Event buffer is still full after "
                            + config.blockTimeout().toMillis() + " ms");
                }
                remaining = notFull.awaitNanos(remaining);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            rejected.incrementAndGet();
            throw new BufferFullException("Interrupted while waiting for buffer space");
        }
        ensureOpen();
    }

    private void ensureOpen() {
        if (closed) {
            throw new WriterClosedException("Event writer is closed");
        }
    }

    /**
     * Writes every batch that is due: full batches, and a partial batch whose oldest event has
     * waited {@code flushInterval}. Does nothing while a retry backoff is running. Safe to call from
     * several threads; calls are serialised so batches reach the sink in order.
     *
     * @return number of events written by this call
     */
    public int flushDue() {
        flushLock.lock();
        try {
            int total = 0;
            while (true) {
                long now = nanoClock.getAsLong();
                if (consecutiveFailures > 0 && now - retryNotBeforeNanos < 0) {
                    return total;
                }
                int size;
                long waited;
                lock.lock();
                try {
                    size = buffer.size();
                    waited = now - oldestNanos;
                } finally {
                    lock.unlock();
                }
                boolean sizeDue = size >= config.batchSize();
                boolean timeDue = size > 0 && waited >= config.flushInterval().toNanos();
                if (!sizeDue && !timeDue) {
                    return total;
                }
                int result = writeOneBatch(now, false);
                if (result < 0) {
                    return total;
                }
                total += result;
            }
        } finally {
            flushLock.unlock();
        }
    }

    /**
     * Writes one batch from the head of the buffer. Must hold {@code flushLock}.
     *
     * @return events written, 0 if a poison batch was dropped, -1 if the attempt failed
     */
    private int writeOneBatch(long now, boolean shuttingDown) {
        List<Event> batch = snapshotHead();
        if (batch.isEmpty()) {
            return 0;
        }
        try {
            sink.writeBatch(batch);
        } catch (Exception e) {
            failedAttempts.incrementAndGet();
            if (shuttingDown) {
                log.warn("Final flush of {} events failed: {}", batch.size(), e.toString());
                return -1;
            }
            consecutiveFailures++;
            if (consecutiveFailures >= config.maxBatchAttempts()) {
                log.error("Dropping batch of {} events after {} failed attempts: {}",
                        batch.size(), consecutiveFailures, e.toString());
                removeHead(batch.size(), now);
                droppedEvents.addAndGet(batch.size());
                consecutiveFailures = 0;
                deadLetter.accept(batch);
                return 0;
            }
            retryNotBeforeNanos = now + backoffNanos(consecutiveFailures);
            log.warn("Batch of {} events failed (attempt {}), retrying later: {}",
                    batch.size(), consecutiveFailures, e.toString());
            return -1;
        }
        removeHead(batch.size(), now);
        consecutiveFailures = 0;
        written.addAndGet(batch.size());
        return batch.size();
    }

    private List<Event> snapshotHead() {
        lock.lock();
        try {
            int n = Math.min(config.batchSize(), buffer.size());
            List<Event> batch = new ArrayList<>(n);
            int i = 0;
            for (Event e : buffer) {
                if (i++ == n) {
                    break;
                }
                batch.add(e);
            }
            return batch;
        } finally {
            lock.unlock();
        }
    }

    private void removeHead(int count, long now) {
        lock.lock();
        try {
            for (int i = 0; i < count; i++) {
                buffer.pollFirst();
            }
            if (!buffer.isEmpty()) {
                oldestNanos = now;
            }
            notFull.signalAll();
        } finally {
            lock.unlock();
        }
    }

    private long backoffNanos(int failures) {
        long initial = config.retryBackoffInitial().toNanos();
        long max = config.retryBackoffMax().toNanos();
        long delay = initial;
        for (int i = 1; i < failures && delay < max; i++) {
            delay = delay > max / 2 ? max : delay * 2;
        }
        return Math.min(delay, max);
    }

    /**
     * Stops accepting events, then makes one write attempt per remaining batch, ignoring any retry
     * backoff.
     *
     * @return number of events that are still buffered because the sink kept failing
     */
    public int drain() {
        lock.lock();
        try {
            closed = true;
            notFull.signalAll();
        } finally {
            lock.unlock();
        }
        flushLock.lock();
        try {
            while (bufferedCount() > 0) {
                if (writeOneBatch(nanoClock.getAsLong(), true) < 0) {
                    break;
                }
            }
            return bufferedCount();
        } finally {
            flushLock.unlock();
        }
    }

    /** Calls {@link #drain()} and logs how many events could not be written. */
    @Override
    public void close() {
        int remaining = drain();
        if (remaining > 0) {
            log.error("Shutdown with {} events not written to ClickHouse", remaining);
        } else {
            log.info("Event writer drained and closed");
        }
    }

    /** Number of events currently buffered. */
    public int bufferedCount() {
        lock.lock();
        try {
            return buffer.size();
        } finally {
            lock.unlock();
        }
    }

    /** Returns a snapshot of the counters. */
    public WriterStats stats() {
        return new WriterStats(bufferedCount(), written.get(), rejected.get(), failedAttempts.get(),
                droppedEvents.get());
    }
}
