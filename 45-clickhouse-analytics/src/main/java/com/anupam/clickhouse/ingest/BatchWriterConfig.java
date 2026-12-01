package com.anupam.clickhouse.ingest;

import java.time.Duration;

/**
 * Settings for {@link BatchingEventWriter}.
 *
 * @param batchSize           events per sink call, and the buffer size that triggers a flush
 * @param maxBuffered         hard limit on buffered events (backpressure starts here)
 * @param flushInterval       longest an event waits in the buffer before a flush is due
 * @param backpressure        policy when the buffer is full
 * @param blockTimeout        how long {@link BackpressurePolicy#BLOCK} waits for space
 * @param maxBatchAttempts    consecutive failures after which a batch is dropped
 * @param retryBackoffInitial delay after the first failure, doubled on each further failure
 * @param retryBackoffMax     upper bound for the retry delay
 */
public record BatchWriterConfig(
        int batchSize,
        int maxBuffered,
        Duration flushInterval,
        BackpressurePolicy backpressure,
        Duration blockTimeout,
        int maxBatchAttempts,
        Duration retryBackoffInitial,
        Duration retryBackoffMax) {

    /** Validates the settings. */
    public BatchWriterConfig {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be at least 1");
        }
        if (maxBuffered < batchSize) {
            throw new IllegalArgumentException("maxBuffered must be at least batchSize");
        }
        if (flushInterval == null || flushInterval.isNegative() || flushInterval.isZero()) {
            throw new IllegalArgumentException("flushInterval must be positive");
        }
        if (backpressure == null) {
            throw new IllegalArgumentException("backpressure must not be null");
        }
        if (blockTimeout == null || blockTimeout.isNegative()) {
            throw new IllegalArgumentException("blockTimeout must not be negative");
        }
        if (maxBatchAttempts < 1) {
            throw new IllegalArgumentException("maxBatchAttempts must be at least 1");
        }
        if (retryBackoffInitial == null || retryBackoffInitial.isNegative()
                || retryBackoffMax == null || retryBackoffMax.compareTo(retryBackoffInitial) < 0) {
            throw new IllegalArgumentException("retry backoff must satisfy 0 <= initial <= max");
        }
    }

    /** Defaults suited to a small demo: 5000 events or 5 seconds, reject when 50000 are buffered. */
    public static BatchWriterConfig defaults() {
        return new BatchWriterConfig(5_000, 50_000, Duration.ofSeconds(5), BackpressurePolicy.REJECT,
                Duration.ofSeconds(1), 5, Duration.ofSeconds(1), Duration.ofSeconds(30));
    }
}
