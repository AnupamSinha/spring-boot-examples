package com.anupam.springai10.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Supplies the scripted chat model and the fake embedding model as beans.
 *
 * <p>The test profile switches every provider off with {@code spring.ai.model.*=none}, so these beans are
 * the only models in the context.
 */
@TestConfiguration(proxyBeanMethods = false)
public class FakeAiConfig {

    /**
     * The scripted chat model.
     *
     * @return the model
     */
    @Bean
    ScriptedChatModel scriptedChatModel() {
        return new ScriptedChatModel();
    }

    /**
     * The fake embedding model.
     *
     * @return the model
     */
    @Bean
    FakeEmbeddingModel fakeEmbeddingModel() {
        return new FakeEmbeddingModel();
    }
}
