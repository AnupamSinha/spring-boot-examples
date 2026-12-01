package com.anupam.ollama.routing;

/**
 * Where a request is sent.
 */
public enum Route {
    /** The local Ollama model. */
    LOCAL,
    /** The hosted OpenAI-compatible endpoint. */
    CLOUD
}
