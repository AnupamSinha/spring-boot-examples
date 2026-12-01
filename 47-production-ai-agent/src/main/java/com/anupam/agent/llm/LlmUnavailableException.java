package com.anupam.agent.llm;

/** Thrown when the LLM could not produce a response, after any retries. */
public class LlmUnavailableException extends RuntimeException {

    private final boolean transientFailure;

    /**
     * Creates the exception.
     *
     * @param message          internal detail (logged, never returned to clients)
     * @param transientFailure true when the failure was transient and retries were exhausted
     * @param cause            underlying error
     */
    public LlmUnavailableException(String message, boolean transientFailure, Throwable cause) {
        super(message, cause);
        this.transientFailure = transientFailure;
    }

    /** True when the failure was transient (retries exhausted), false for permanent errors. */
    public boolean isTransientFailure() {
        return transientFailure;
    }
}
