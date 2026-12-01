package com.anupam.ollama;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.ollama.health.OllamaHealthIndicator;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

/**
 * Starts the full application with the real Ollama auto-configuration while no Ollama is running. Creating the
 * models must not open a connection.
 */
@SpringBootTest
@ActiveProfiles("test")
class ContextLoadsWithoutOllamaTest {

    @Autowired
    ApplicationContext context;

    @Autowired
    OllamaHealthIndicator healthIndicator;

    @Test
    void contextStartsWithTheRealOllamaBeansAndNoServer() {
        assertThat(context.getBean(OllamaChatModel.class)).isNotNull();
        assertThat(context.getBean(EmbeddingModel.class)).isInstanceOf(OllamaEmbeddingModel.class);
    }

    @Test
    void bootsOwnTaskExecutorIsStillUsedForStreamingResponses() {
        // A user-defined Executor bean would make Boot skip it, and Spring MVC would fall back to
        // SimpleAsyncTaskExecutor for SSE responses
        assertThat(context.containsBean("applicationTaskExecutor")).isTrue();
    }

    @Test
    void healthIsDownInsteadOfThrowingWhenOllamaIsAbsent() {
        assertThat(healthIndicator.health().getStatus()).isEqualTo(Status.DOWN);
    }
}
