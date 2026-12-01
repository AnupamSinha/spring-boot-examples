package com.anupam.redisstreams.core;

/**
 * The entry cannot be decoded. Retrying will not help, so it goes straight to the dead-letter stream.
 *
 * @author Anupam
 */
public class MalformedEventException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message what is wrong
     * @param cause   underlying error, may be {@code null}
     */
    public MalformedEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
