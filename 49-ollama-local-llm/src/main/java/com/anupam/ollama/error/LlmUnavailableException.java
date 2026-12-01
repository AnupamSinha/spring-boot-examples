package com.anupam.ollama.error;

/**
 * Thrown when no backend could answer a request.
 */
public class LlmUnavailableException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message what failed and what to do about it
     * @param cause   the underlying failure, may be null
     */
    public LlmUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
