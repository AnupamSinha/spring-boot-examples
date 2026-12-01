package com.anupam.taskqueue.core;

/**
 * A task submission was rejected: bad payload or bad option.
 *
 * @author Anupam
 */
public class InvalidTaskException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message why the submission is invalid
     */
    public InvalidTaskException(String message) {
        super(message);
    }

    /**
     * Creates the exception.
     *
     * @param message why the submission is invalid
     * @param cause   underlying error
     */
    public InvalidTaskException(String message, Throwable cause) {
        super(message, cause);
    }
}
