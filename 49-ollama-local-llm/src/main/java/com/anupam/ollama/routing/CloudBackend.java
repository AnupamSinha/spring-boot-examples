package com.anupam.ollama.routing;

import com.anupam.ollama.config.LlmProperties;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * Backend for any endpoint that implements the OpenAI chat completions request shape
 * ({@code POST /v1/chat/completions}). It uses a plain {@link RestClient}, so the demo does not need a provider
 * SDK or API key to run. Disabled unless {@code llm.cloud.enabled=true}.
 */
public class CloudBackend implements LlmBackend {

    private final LlmProperties.Cloud config;
    private final RestClient restClient;

    /**
     * Creates the backend.
     *
     * @param config     cloud settings
     * @param restClient client with the base URL applied, may be null when the backend is disabled
     */
    public CloudBackend(LlmProperties.Cloud config, RestClient restClient) {
        this.config = config;
        this.restClient = restClient;
    }

    @Override
    public String name() {
        return "cloud";
    }

    @Override
    public boolean available() {
        return config.enabled() && restClient != null && !config.model().isBlank();
    }

    @Override
    public String complete(String prompt) {
        if (!available()) {
            throw new IllegalStateException("Cloud backend is not enabled");
        }
        Map<String, Object> body = Map.of(
                "model", config.model(),
                "messages", List.of(Map.of("role", "user", "content", prompt)),
                "stream", false);
        RestClient.RequestBodySpec request = restClient.post()
                .uri("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON);
        if (!config.apiKey().isBlank()) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + config.apiKey());
        }
        JsonNode response = request.body(body).retrieve().body(JsonNode.class);
        JsonNode content = response == null ? null : response.path("choices").path(0).path("message")
                .path("content");
        if (content == null || !content.isTextual()) {
            throw new IllegalStateException("Cloud response has no choices[0].message.content");
        }
        return content.asText();
    }
}
