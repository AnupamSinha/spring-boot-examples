package com.anupam.ollama.health;

import java.util.List;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;

/**
 * Reports DOWN if Ollama cannot be reached or a required model is not installed. Exposed as
 * {@code /actuator/health/ollama}.
 */
public class OllamaHealthIndicator implements HealthIndicator {

    private final OllamaTagsClient tagsClient;
    private final RequiredModels required;
    private final String baseUrl;

    /**
     * Creates the indicator.
     *
     * @param tagsClient client for {@code /api/tags}
     * @param required   models the application needs
     * @param baseUrl    the Ollama URL, shown in the details
     */
    public OllamaHealthIndicator(OllamaTagsClient tagsClient, RequiredModels required, String baseUrl) {
        this.tagsClient = tagsClient;
        this.required = required;
        this.baseUrl = baseUrl;
    }

    @Override
    public Health health() {
        List<String> installed;
        try {
            installed = tagsClient.installedModels();
        } catch (RuntimeException e) {
            return Health.down().withDetail("url", baseUrl).withDetail("error", e.getClass().getSimpleName()).build();
        }
        List<String> missing = ModelAvailability.missing(installed, required.names());
        Health.Builder builder = missing.isEmpty() ? Health.up() : Health.down();
        return builder.withDetail("url", baseUrl)
                .withDetail("installedModels", installed.size())
                .withDetail("missingModels", missing)
                .build();
    }
}
