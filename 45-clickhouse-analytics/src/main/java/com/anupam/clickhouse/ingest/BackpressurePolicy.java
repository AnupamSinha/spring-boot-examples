package com.anupam.clickhouse.ingest;

/** What {@link BatchingEventWriter#offer} does when the buffer is full. */
public enum BackpressurePolicy {

    /** Fail immediately with {@link BufferFullException}. The HTTP layer maps this to 503. */
    REJECT,

    /** Wait up to the configured block timeout for space, then fail with {@link BufferFullException}. */
    BLOCK
}
