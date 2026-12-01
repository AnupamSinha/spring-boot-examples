package com.anupam.clickhouse.ingest;

/** Thrown when an event is offered to a writer that is shutting down or closed. */
public class WriterClosedException extends RuntimeException {

    /** Creates the exception with the given message. */
    public WriterClosedException(String message) {
        super(message);
    }
}
