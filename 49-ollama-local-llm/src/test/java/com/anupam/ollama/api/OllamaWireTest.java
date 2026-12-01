package com.anupam.ollama.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.ollama.support.FakeOllamaServer;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Runs the real Spring AI Ollama chat and embedding models against an in-process imitation of the Ollama HTTP
 * API. It checks the option names on the wire, streaming without a WebFlux server, the tool calling loop, the
 * embedding endpoint and the tags endpoint. It cannot say anything about real model behaviour.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OllamaWireTest {

    // Started during class initialisation, before the Spring context reads the property below
    static final FakeOllamaServer OLLAMA = new FakeOllamaServer();

    @DynamicPropertySource
    static void ollamaUrl(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.ollama.base-url", OLLAMA::url);
    }

    @AfterAll
    static void stop() {
        OLLAMA.stop();
    }

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void clear() {
        OLLAMA.reset();
        OLLAMA.setInstalledModels(List.of("llama3.1:8b", "nomic-embed-text:latest"));
    }

    @Test
    void perRequestOptionsUseOllamasOptionNamesOnTheWire() throws Exception {
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hi\",\"temperature\":0.0,\"numPredict\":10,\"keepAlive\":\"10m\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Plain answer."));

        JsonNode body = OLLAMA.requests("/api/chat").get(0).body();
        assertThat(body.path("model").asText()).isEqualTo("llama3.1:8b");
        assertThat(body.path("stream").asBoolean()).isFalse();
        assertThat(body.path("keep_alive").asText()).isEqualTo("10m");
        assertThat(body.path("options").path("num_predict").asInt()).isEqualTo(10);
        assertThat(body.path("options").path("temperature").asDouble()).isEqualTo(0.0);
        // configured defaults still apply to what the request did not override
        assertThat(body.path("options").path("num_ctx").asInt()).isEqualTo(4096);
    }

    @Test
    void streamingWorksInSpringMvcWithoutAWebFluxServer() throws Exception {
        MvcResult started = mvc.perform(get("/api/chat/stream").param("message", "hi"))
                .andExpect(request().asyncStarted()).andReturn();
        String body = mvc.perform(asyncDispatch(started)).andReturn().getResponse().getContentAsString();

        assertThat(body).contains("data:Hello ").contains("data:from ").contains("data:Ollama");
        assertThat(body).contains("event:done");
        assertThat(OLLAMA.requests("/api/chat").get(0).body().path("stream").asBoolean()).isTrue();
    }

    @Test
    void toolCallingLoopRunsTheJavaMethodAndSendsItsResultBack() throws Exception {
        mvc.perform(post("/api/tools/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the status of order 10482?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Order 10482 is shipped."));

        List<FakeOllamaServer.Seen> calls = OLLAMA.requests("/api/chat");
        assertThat(calls).hasSize(2);
        JsonNode first = calls.get(0).body();
        assertThat(first.path("tools").get(0).path("function").path("name").asText()).isEqualTo("findOrder");
        assertThat(first.path("model").asText()).isEqualTo("llama3.1:8b");
        JsonNode second = calls.get(1).body();
        JsonNode toolMessage = second.path("messages").get(second.path("messages").size() - 1);
        assertThat(toolMessage.path("role").asText()).isEqualTo("tool");
        assertThat(toolMessage.path("content").asText()).contains("Order 10482 is SHIPPED");
    }

    @Test
    void ragEmbedsThroughApiEmbedAndRetrievesOverTheWire() throws Exception {
        mvc.perform(post("/api/rag/documents").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Wire test: refunds are processed within five business days.\","
                                + "\"source\":\"wire\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/rag/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"refunds processed within five business days\","
                                + "\"source\":\"wire\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources[0].source").value("wire"));

        List<FakeOllamaServer.Seen> embeds = OLLAMA.requests("/api/embed");
        List<String> inputs = embeds.stream().map(e -> e.body().path("input").toString()).toList();
        assertThat(embeds.get(0).body().path("model").asText()).isEqualTo("nomic-embed-text");
        assertThat(embeds.get(0).body().path("input").isArray()).isTrue();
        assertThat(inputs).anyMatch(i -> i.contains("Wire test: refunds are processed"));   // the document chunk
        assertThat(inputs).anyMatch(i -> i.contains("refunds processed within five business days")); // query

    }

    @Test
    void healthEndpointReadsApiTagsOverRealHttp() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/actuator/health/ollama"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        assertThat(OLLAMA.requests("/api/tags")).isNotEmpty();

        OLLAMA.setInstalledModels(List.of("llama3.1:8b"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/actuator/health/ollama"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.details.missingModels[0]").value("nomic-embed-text"));
    }
}
