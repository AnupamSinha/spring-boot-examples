package com.anupam.taskqueue.core;

/**
 * No handler is registered for the requested task type.
 *
 * @author Anupam
 */
public class UnknownTaskTypeException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param type the unknown type
     */
    public UnknownTaskTypeException(String type) {
        super("Unknown task type: " + type);
    }
}
