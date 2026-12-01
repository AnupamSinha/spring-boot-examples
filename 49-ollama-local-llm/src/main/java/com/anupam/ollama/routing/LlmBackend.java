package com.anupam.ollama.routing;

/**
 * A place a prompt can be sent to. The router depends on this interface, not on a provider.
 */
public interface LlmBackend {

    /**
     * Returns a short name for logs and responses.
     *
     * @return the backend name
     */
    String name();

    /**
     * Tells whether the backend is configured and may be used.
     *
     * @return true if requests may be sent
     */
    boolean available();

    /**
     * Sends a single prompt and waits for the full answer.
     *
     * @param prompt the user prompt
     * @return the answer text
     * @throws RuntimeException if the backend fails
     */
    String complete(String prompt);
}
