package com.anupam.springai10.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Application settings under the {@code supportbot} prefix.
 *
 * <p>These are the example's own settings. The Spring AI settings live under {@code spring.ai.*}.
 *
 * @param memory settings for the chat memory window
 * @param rag settings for retrieval augmented generation
 * @param ingestOnStartup whether policy documents are embedded and loaded when the application starts
 * @param policyLocation resource pattern of the policy text files
 */
@ConfigurationProperties(prefix = "supportbot")
public record SupportBotProperties(
        @DefaultValue Memory memory,
        @DefaultValue Rag rag,
        @DefaultValue("true") boolean ingestOnStartup,
        @DefaultValue("classpath:policies/*.txt") String policyLocation) {

    /**
     * Chat memory settings.
     *
     * @param maxMessages upper bound of messages kept per conversation (system messages are kept)
     */
    public record Memory(@DefaultValue("20") int maxMessages) {
    }

    /**
     * Retrieval settings.
     *
     * @param topK number of chunks retrieved per question
     * @param similarityThreshold minimum similarity score, 0.0 accepts everything
     */
    public record Rag(@DefaultValue("4") int topK, @DefaultValue("0.0") double similarityThreshold) {
    }
}
