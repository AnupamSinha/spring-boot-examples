package com.anupam.clickhouse.ingest;

/** Thrown when the writer's bounded buffer has no room for another event. */
public class BufferFullException extends RuntimeException {

    /** Creates the exception with the given message. */
    public BufferFullException(String message) {
        super(message);
    }
}
