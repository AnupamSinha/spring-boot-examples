package com.anupam.ollama.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class OllamaHealthTest {

    private static final String BASE = "http://ollama.test:11434";
    private static final String TAGS = """
            {"models":[
              {"name":"llama3.1:8b","model":"llama3.1:8b","size":4920753328,"digest":"abc","details":{"family":"llama"}},
              {"name":"nomic-embed-text:latest","model":"nomic-embed-text:latest","size":274302450}
            ]}""";

    private MockRestServiceServer server;
    private OllamaTagsClient tagsClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        tagsClient = new OllamaTagsClient(builder.build());
    }

    private OllamaHealthIndicator indicator(String... required) {
        return new OllamaHealthIndicator(tagsClient, new RequiredModels(List.of(required)), BASE);
    }

    @Test
    void readsModelNamesFromApiTagsIgnoringUnknownFields() {
        server.expect(requestTo(BASE + "/api/tags")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(TAGS, MediaType.APPLICATION_JSON));

        assertThat(tagsClient.installedModels()).containsExactly("llama3.1:8b", "nomic-embed-text:latest");
        server.verify();
    }

    @Test
    void isUpWhenAllRequiredModelsAreInstalled() {
        server.expect(requestTo(BASE + "/api/tags"))
                .andRespond(withSuccess(TAGS, MediaType.APPLICATION_JSON));

        Health health = indicator("llama3.1:8b", "nomic-embed-text").health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("installedModels", 2);
    }

    @Test
    void isDownAndListsMissingModels() {
        server.expect(requestTo(BASE + "/api/tags"))
                .andRespond(withSuccess(TAGS, MediaType.APPLICATION_JSON));

        Health health = indicator("llama3.1:8b", "mistral:7b").health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("missingModels", List.of("mistral:7b"));
    }

    @Test
    void isDownWhenOllamaAnswersWithAnError() {
        server.expect(requestTo(BASE + "/api/tags")).andRespond(withServerError());

        Health health = indicator("llama3.1:8b").health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsKey("error");
    }

    @Test
    void isDownWhenOllamaIsUnreachable() {
        server.expect(requestTo(BASE + "/api/tags")).andRespond(request -> {
            throw new IOException("Connection refused");
        });

        Health health = indicator("llama3.1:8b").health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails().get("error")).isEqualTo("ResourceAccessException");
    }
}
