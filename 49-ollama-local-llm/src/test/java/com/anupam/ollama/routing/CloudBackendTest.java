package com.anupam.ollama.routing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.anupam.ollama.config.LlmProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CloudBackendTest {

    @Test
    void sendsAnOpenAiStyleRequestAndReadsTheFirstChoice() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://cloud.example.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://cloud.example.test/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(jsonPath("$.model").value("some-model"))
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andExpect(jsonPath("$.messages[0].content").value("hello"))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"hi there\"}}]}",
                        MediaType.APPLICATION_JSON));
        CloudBackend backend = new CloudBackend(
                new LlmProperties.Cloud(true, "https://cloud.example.test", "test-key", "some-model"),
                builder.build());

        assertThat(backend.available()).isTrue();
        assertThat(backend.complete("hello")).isEqualTo("hi there");
        server.verify();
    }

    @Test
    void isUnavailableWhenDisabledOrWithoutModel() {
        RestClient client = RestClient.builder().baseUrl("https://cloud.example.test").build();

        assertThat(new CloudBackend(new LlmProperties.Cloud(false, "https://x", "k", "m"), client).available())
                .isFalse();
        assertThat(new CloudBackend(new LlmProperties.Cloud(true, "https://x", "k", ""), client).available())
                .isFalse();
        assertThat(new CloudBackend(new LlmProperties.Cloud(true, "", "k", "m"), null).available()).isFalse();
    }

    @Test
    void refusesToCallWhenDisabled() {
        CloudBackend backend = new CloudBackend(new LlmProperties.Cloud(false, "", "", ""), null);

        assertThatThrownBy(() -> backend.complete("hi")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsAResponseWithoutContent() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://cloud.example.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://cloud.example.test/v1/chat/completions"))
                .andRespond(withSuccess("{\"choices\":[]}", MediaType.APPLICATION_JSON));
        CloudBackend backend = new CloudBackend(
                new LlmProperties.Cloud(true, "https://cloud.example.test", "", "m"), builder.build());

        assertThatThrownBy(() -> backend.complete("hi")).isInstanceOf(IllegalStateException.class);
    }
}
