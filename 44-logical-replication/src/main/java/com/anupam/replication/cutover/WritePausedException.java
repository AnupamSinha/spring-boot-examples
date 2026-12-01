package com.anupam.replication.cutover;

/**
 * Thrown when a write could not enter the write gate in time because a switch is in progress. Callers should
 * retry shortly; nothing was written.
 */
public class WritePausedException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message what happened
     */
    public WritePausedException(String message) {
        super(message);
    }
}
