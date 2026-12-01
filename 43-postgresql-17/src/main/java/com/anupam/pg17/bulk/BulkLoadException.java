package com.anupam.pg17.bulk;

/**
 * Raised when PostgreSQL rejects a COPY, for example because of a constraint violation or a row with
 * the wrong number of columns (neither is skipped by {@code ON_ERROR ignore}).
 */
public class BulkLoadException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message database error text
     * @param cause   underlying exception
     */
    public BulkLoadException(String message, Throwable cause) {
        super(message, cause);
    }
}
