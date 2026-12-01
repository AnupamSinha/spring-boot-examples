package com.anupam.clickhouse.event;

import java.util.List;

/**
 * Destination for batches of events. The batching writer depends on this interface, so tests
 * can replace the database with a fake.
 */
@FunctionalInterface
public interface EventSink {

    /**
     * Writes the batch. Must either write all events or throw. The caller keeps the events and
     * retries the same batch after an exception, so a sink that fails after a partial write can
     * cause duplicates (at-least-once delivery).
     *
     * @param batch events to write, never empty
     * @throws Exception if the write failed
     */
    void writeBatch(List<Event> batch) throws Exception;
}
