package com.anupam.ollama.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Replaces the Ollama chat and embedding models with fakes. Use together with
 * {@code spring.ai.model.chat=none} and {@code spring.ai.model.embedding=none}.
 */
@TestConfiguration
public class FakeModelsConfig {

    @Bean
    public ScriptedChatModel scriptedChatModel() {
        return ScriptedChatModel.replying("fake reply");
    }

    @Bean
    public HashEmbeddingModel hashEmbeddingModel() {
        return new HashEmbeddingModel();
    }
}
