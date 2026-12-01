package com.anupam.taskqueue.core;

/**
 * Thrown by a handler when retrying cannot help, for example because the payload is invalid.
 * The task goes straight to the dead-letter queue.
 *
 * @author Anupam
 */
public class PermanentFailureException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message what went wrong
     */
    public PermanentFailureException(String message) {
        super(message);
    }

    /**
     * Creates the exception.
     *
     * @param message what went wrong
     * @param cause   underlying error
     */
    public PermanentFailureException(String message, Throwable cause) {
        super(message, cause);
    }
}
