package com.anupam.clickhouse.config;

import com.anupam.clickhouse.ingest.BackpressurePolicy;
import com.anupam.clickhouse.ingest.BatchWriterConfig;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Application settings under the {@code analytics} prefix.
 *
 * @param schema schema initialisation
 * @param writer batching writer
 */
@ConfigurationProperties(prefix = "analytics")
public record AnalyticsProperties(@DefaultValue Schema schema, @DefaultValue Writer writer) {

    /**
     * Schema settings.
     *
     * @param autoCreate apply {@code clickhouse/schema.sql} at startup
     */
    public record Schema(@DefaultValue("true") boolean autoCreate) {
    }

    /**
     * Batching writer settings, see {@link BatchWriterConfig}.
     *
     * @param batchSize           events per insert
     * @param maxBuffered         buffer bound
     * @param flushInterval       longest wait before a partial batch is written
     * @param tick                how often the flush thread checks for due work
     * @param backpressure        {@code REJECT} or {@code BLOCK}
     * @param blockTimeout        wait for space under {@code BLOCK}
     * @param maxBatchAttempts    failures before a batch is dropped
     * @param retryBackoffInitial first retry delay
     * @param retryBackoffMax     largest retry delay
     */
    public record Writer(
            @DefaultValue("5000") int batchSize,
            @DefaultValue("50000") int maxBuffered,
            @DefaultValue("5s") Duration flushInterval,
            @DefaultValue("250ms") Duration tick,
            @DefaultValue("REJECT") BackpressurePolicy backpressure,
            @DefaultValue("1s") Duration blockTimeout,
            @DefaultValue("5") int maxBatchAttempts,
            @DefaultValue("1s") Duration retryBackoffInitial,
            @DefaultValue("30s") Duration retryBackoffMax) {

        /** Converts to the writer's own config type, which validates the values. */
        public BatchWriterConfig toConfig() {
            return new BatchWriterConfig(batchSize, maxBuffered, flushInterval, backpressure, blockTimeout,
                    maxBatchAttempts, retryBackoffInitial, retryBackoffMax);
        }
    }
}
