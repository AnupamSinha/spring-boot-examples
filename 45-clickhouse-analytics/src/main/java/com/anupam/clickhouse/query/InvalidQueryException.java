package com.anupam.clickhouse.query;

/** Thrown when a query parameter is outside what the API allows. Mapped to HTTP 400. */
public class InvalidQueryException extends RuntimeException {

    /** Creates the exception with the given message. */
    public InvalidQueryException(String message) {
        super(message);
    }
}
