package com.anupam.ollama.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Application settings under the {@code llm} prefix. Ollama connection and model settings stay under
 * {@code spring.ai.ollama}.
 *
 * @param memory       conversation memory settings
 * @param routing      hybrid routing settings
 * @param cloud        cloud backend settings (disabled by default)
 * @param startupCheck startup model availability check
 * @param rag          retrieval settings
 * @param tools        tool calling settings
 */
@ConfigurationProperties(prefix = "llm")
public record LlmProperties(
        @DefaultValue Memory memory,
        @DefaultValue Routing routing,
        @DefaultValue Cloud cloud,
        @DefaultValue StartupCheck startupCheck,
        @DefaultValue Rag rag,
        @DefaultValue Tools tools) {

    /**
     * Conversation memory settings.
     *
     * @param tokenBudget estimated tokens of history that may be sent with each request. It must leave room for
     *                    the system prompt, the new message and {@code num-predict} inside {@code num-ctx}
     */
    public record Memory(@DefaultValue("3000") int tokenBudget) {
    }

    /**
     * Hybrid routing settings.
     *
     * @param complexityThreshold requests scoring at or above this value prefer the cloud backend
     * @param localTimeout        how long the router waits for the local backend before giving up on it
     * @param cloudFallback       whether a failed local call may be retried on the cloud backend
     */
    public record Routing(
            @DefaultValue("5") int complexityThreshold,
            @DefaultValue("30s") Duration localTimeout,
            @DefaultValue("true") boolean cloudFallback) {
    }

    /**
     * Settings for an OpenAI-compatible cloud endpoint.
     *
     * @param enabled whether the cloud backend may be used
     * @param baseUrl base URL of the endpoint, without a trailing path
     * @param apiKey  bearer token, supply it through an environment variable
     * @param model   model name sent to the endpoint
     */
    public record Cloud(
            @DefaultValue("false") boolean enabled,
            @DefaultValue("") String baseUrl,
            @DefaultValue("") String apiKey,
            @DefaultValue("") String model) {
    }

    /**
     * Startup model check settings.
     *
     * @param mode what to do when Ollama is unreachable or a required model is not installed
     */
    public record StartupCheck(@DefaultValue("FAIL") Mode mode) {

        /** Reaction to a failed startup check. */
        public enum Mode {
            /** Abort startup with an explanatory message. */
            FAIL,
            /** Log a warning and continue. */
            WARN,
            /** Skip the check. */
            OFF
        }
    }

    /**
     * Retrieval settings.
     *
     * @param topK                maximum number of chunks passed to the model
     * @param similarityThreshold minimum cosine similarity for a chunk to count as relevant
     * @param chunkSize           target chunk size in tokens, as counted by the splitter
     */
    public record Rag(
            @DefaultValue("4") int topK,
            @DefaultValue("0.5") double similarityThreshold,
            @DefaultValue("300") int chunkSize) {
    }

    /**
     * Tool calling settings.
     *
     * @param model Ollama model used for tool calls. It must be listed with the "tools" capability in the Ollama
     *              library
     */
    public record Tools(@DefaultValue("llama3.1:8b") String model) {
    }
}
