package com.anupam.clickhouse.ingest;

/**
 * Snapshot of the writer's counters.
 *
 * @param buffered       events currently waiting in the buffer
 * @param written        events successfully handed to the sink
 * @param rejected       events refused because the buffer was full
 * @param failedAttempts sink calls that threw
 * @param droppedEvents  events discarded after a batch exhausted its attempts
 */
public record WriterStats(int buffered, long written, long rejected, long failedAttempts, long droppedEvents) {
}
