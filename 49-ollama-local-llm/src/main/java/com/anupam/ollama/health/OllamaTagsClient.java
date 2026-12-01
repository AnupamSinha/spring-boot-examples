package com.anupam.ollama.health;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import org.springframework.web.client.RestClient;

/**
 * Reads the list of installed models from {@code GET /api/tags}.
 */
public class OllamaTagsClient {

    /**
     * Response of {@code /api/tags}.
     *
     * @param models installed models
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record TagsResponse(List<Tag> models) {
    }

    /**
     * One installed model.
     *
     * @param name model name including tag, for example {@code llama3.1:8b}
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Tag(String name) {
    }

    private final RestClient restClient;

    /**
     * Creates the client.
     *
     * @param restClient a client whose base URL is the Ollama server and which has short timeouts
     */
    public OllamaTagsClient(RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Lists installed model names.
     *
     * @return model names including tags
     * @throws org.springframework.web.client.RestClientException if Ollama is unreachable or answers with an
     *                                                            error
     */
    public List<String> installedModels() {
        TagsResponse response = restClient.get().uri("/api/tags").retrieve().body(TagsResponse.class);
        if (response == null || response.models() == null) {
            return List.of();
        }
        return response.models().stream().map(Tag::name).toList();
    }
}
