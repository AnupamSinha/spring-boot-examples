package com.anupam.ollama.health;

import com.anupam.ollama.config.LlmProperties;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Wires the tags client, the health indicator and the startup check.
 */
@Configuration
public class OllamaHealthConfig {

    /**
     * Creates the tags client with short timeouts, so a hung Ollama cannot hang health checks.
     *
     * @param baseUrl the Ollama URL
     * @return the client
     */
    @Bean
    public OllamaTagsClient ollamaTagsClient(@Value("${spring.ai.ollama.base-url:http://localhost:11434}") String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        return new OllamaTagsClient(RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build());
    }

    /**
     * Collects the model names from configuration: the chat model, the tool model and the embedding model.
     *
     * @param properties     application settings
     * @param chatModel      the configured chat model
     * @param embeddingModel the configured embedding model
     * @return the required models without duplicates
     */
    @Bean
    public RequiredModels requiredModels(LlmProperties properties,
                                         @Value("${spring.ai.ollama.chat.model:llama3.1:8b}") String chatModel,
                                         @Value("${spring.ai.ollama.embedding.model:nomic-embed-text}") String embeddingModel) {
        Set<String> names = new LinkedHashSet<>();
        names.add(chatModel);
        names.add(properties.tools().model());
        names.add(embeddingModel);
        return new RequiredModels(java.util.List.copyOf(names));
    }

    /**
     * Creates the health indicator, exposed as the {@code ollama} component.
     *
     * @param tagsClient client for {@code /api/tags}
     * @param required   required models
     * @param baseUrl    the Ollama URL
     * @return the indicator
     */
    @Bean
    public OllamaHealthIndicator ollamaHealthIndicator(OllamaTagsClient tagsClient, RequiredModels required,
            @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String baseUrl) {
        return new OllamaHealthIndicator(tagsClient, required, baseUrl);
    }

    /**
     * Creates the startup check.
     *
     * @param tagsClient client for {@code /api/tags}
     * @param required   required models
     * @param properties application settings
     * @param baseUrl    the Ollama URL
     * @return the runner
     */
    @Bean
    public ModelCheckRunner modelCheckRunner(OllamaTagsClient tagsClient, RequiredModels required,
            LlmProperties properties, @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String baseUrl) {
        return new ModelCheckRunner(tagsClient, required, baseUrl, properties.startupCheck().mode());
    }
}
