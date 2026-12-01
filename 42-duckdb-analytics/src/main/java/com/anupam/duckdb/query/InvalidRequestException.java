package com.anupam.duckdb.query;

/** Thrown when a request value is not on a whitelist or is out of range. Mapped to HTTP 400. */
public class InvalidRequestException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message explanation shown to the client; must not echo large or sensitive input
     */
    public InvalidRequestException(String message) {
        super(message);
    }
}
