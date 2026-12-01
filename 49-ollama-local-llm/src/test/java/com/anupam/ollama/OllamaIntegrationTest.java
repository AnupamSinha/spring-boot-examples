package com.anupam.ollama;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.anupam.ollama.health.ModelAvailability;
import com.anupam.ollama.health.OllamaTagsClient;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Talks to a real Ollama. It is skipped unless the {@code OLLAMA_URL} environment variable points to a server
 * that answers {@code /api/tags} and has the model named by {@code OLLAMA_TEST_MODEL} (default
 * {@code llama3.1:8b}). Run it with {@code OLLAMA_URL=http://localhost:11434 mvn test}.
 */
class OllamaIntegrationTest {

    private static String url;
    private static String model;

    // Called from the test method, not from @BeforeAll, so that surefire reports the test as skipped
    private static void requireOllama() {
        url = System.getenv("OLLAMA_URL");
        model = System.getenv().getOrDefault("OLLAMA_TEST_MODEL", "llama3.1:8b");
        assumeTrue(url != null && !url.isBlank(), "OLLAMA_URL is not set, skipping");
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        List<String> installed;
        try {
            installed = new OllamaTagsClient(RestClient.builder().baseUrl(url).requestFactory(factory).build())
                    .installedModels();
        } catch (RuntimeException e) {
            assumeTrue(false, "Ollama at " + url + " is not reachable, skipping");
            return;
        }
        assumeTrue(ModelAvailability.missing(installed, List.of(model)).isEmpty(),
                "Model " + model + " is not installed at " + url + ", skipping");
    }

    @Test
    void realModelAnswers() {
        requireOllama();
        OllamaChatModel chatModel = OllamaChatModel.builder()
                .ollamaApi(OllamaApi.builder().baseUrl(url).build())
                .defaultOptions(OllamaOptions.builder().model(model).build())
                .build();

        String answer = ChatClient.builder(chatModel).build().prompt()
                .user("Reply with one short sentence about the sea.")
                .options(OllamaOptions.builder().temperature(0.0).numPredict(30).build())
                .call()
                .content();

        // Only checks that a real round trip works. Model output is not deterministic, so no exact match.
        assertThat(answer).isNotBlank();
    }
}
