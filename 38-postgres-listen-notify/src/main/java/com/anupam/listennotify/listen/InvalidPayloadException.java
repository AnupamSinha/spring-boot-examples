package com.anupam.listennotify.listen;

/**
 * Thrown when a notification payload is not the expected {@code {"id": <positive integer>}} object.
 *
 * @author Anupam
 */
public class InvalidPayloadException extends IllegalArgumentException {

    /**
     * Creates the exception.
     *
     * @param message what is wrong with the payload
     */
    public InvalidPayloadException(String message) {
        super(message);
    }
}
