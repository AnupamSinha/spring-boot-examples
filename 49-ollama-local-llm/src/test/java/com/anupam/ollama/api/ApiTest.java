package com.anupam.ollama.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.ollama.health.OllamaTagsClient;
import com.anupam.ollama.support.FakeModelsConfig;
import com.anupam.ollama.support.ScriptedChatModel;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {"spring.ai.model.chat=none", "spring.ai.model.embedding=none"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FakeModelsConfig.class)
class ApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ScriptedChatModel chatModel;

    @MockitoBean
    OllamaTagsClient tagsClient;

    @BeforeEach
    void reset() {
        chatModel.respondWith(p -> "fake reply");
    }

    @Test
    void chatReturnsTheModelReplyAndPassesPerRequestOptions() throws Exception {
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hi\",\"temperature\":0.0,\"numPredict\":10,\"keepAlive\":\"10m\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("fake reply"));

        OllamaOptions sent = (OllamaOptions) chatModel.lastPrompt().getOptions();
        assertThat(sent.getTemperature()).isEqualTo(0.0);
        assertThat(sent.getNumPredict()).isEqualTo(10);
        assertThat(sent.getKeepAlive()).isEqualTo("10m");
    }

    @Test
    void chatRejectsInvalidInput() throws Exception {
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hi\",\"temperature\":5}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hi\",\"keepAlive\":\"forever\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void modelFailureBecomes503() throws Exception {
        chatModel.respondWith(p -> {
            throw new IllegalStateException("connection refused");
        });

        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"hi\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void streamSendsTokenEventsThenDone() throws Exception {
        chatModel.respondWith(p -> "Hello streaming world");

        MvcResult started = mvc.perform(get("/api/chat/stream").param("message", "hi"))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult result = mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).contains("event:token").contains("data:Hello").contains("data:streaming");
        assertThat(body).contains("event:done");
        assertThat(body.indexOf("event:done")).isGreaterThan(body.lastIndexOf("data:world"));
    }

    @Test
    void streamReportsAnErrorEventWhenTheModelFails() throws Exception {
        chatModel.respondWith(p -> {
            throw new IllegalStateException("connection refused");
        });

        MvcResult started = mvc.perform(get("/api/chat/stream").param("message", "hi"))
                .andExpect(request().asyncStarted()).andReturn();
        String body = mvc.perform(asyncDispatch(started)).andReturn().getResponse().getContentAsString();

        assertThat(body).contains("event:error").doesNotContain("event:done");
    }

    @Test
    void structuredOutputReturnsTheParsedRecord() throws Exception {
        chatModel.respondWith(p ->
                "{\"vendor\":\"Acme\",\"invoiceNumber\":\"INV-7\",\"totalCents\":1250,\"currency\":\"EUR\"}");

        mvc.perform(post("/api/extract/invoice").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Invoice INV-7 from Acme, total 12.50 EUR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vendor").value("Acme"))
                .andExpect(jsonPath("$.totalCents").value(1250))
                .andExpect(jsonPath("$.currency").value("EUR"));
    }

    @Test
    void structuredOutputReturns422WhenTheModelKeepsFailing() throws Exception {
        chatModel.respondWith(p -> "no json here");

        mvc.perform(post("/api/extract/invoice").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"garbage\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void toolEndpointPinsTheToolModel() throws Exception {
        mvc.perform(post("/api/tools/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the status of order 10482?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("fake reply"));

        OllamaOptions sent = (OllamaOptions) chatModel.lastPrompt().getOptions();
        assertThat(sent.getModel()).isEqualTo("llama3.1:8b");
        assertThat(sent.getTemperature()).isEqualTo(0.0);
    }

    @Test
    void conversationKeepsHistoryAndCanBeDeleted() throws Exception {
        mvc.perform(post("/api/conversations/demo-1/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"my name is Ada\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/conversations/demo-1/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"what is my name?\"}"))
                .andExpect(status().isOk());

        assertThat(chatModel.lastPrompt().getContents()).contains("my name is Ada");

        mvc.perform(get("/api/conversations/demo-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].role").value("USER"));
        mvc.perform(delete("/api/conversations/demo-1")).andExpect(status().isNoContent());
        mvc.perform(get("/api/conversations/demo-1")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void conversationIdIsValidated() throws Exception {
        mvc.perform(get("/api/conversations/bad id!")).andExpect(status().isBadRequest());
    }

    @Test
    void ragIndexesAndAnswersFromTheDocument() throws Exception {
        chatModel.respondWith(p -> "Five business days.");

        mvc.perform(post("/api/rag/documents").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Refunds are processed within five business days after approval.\","
                                + "\"source\":\"policy\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.chunks").value(1));
        mvc.perform(post("/api/rag/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"How are refunds processed in business days?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Five business days."))
                .andExpect(jsonPath("$.sources[0].source").value("policy"));

        assertThat(chatModel.lastPrompt().getContents()).contains("Refunds are processed");
    }

    @Test
    void routeAnswersLocallyAndReportsTheBackend() throws Exception {
        mvc.perform(post("/api/route").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hello\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("fake reply"))
                .andExpect(jsonPath("$.backend").value("local"))
                .andExpect(jsonPath("$.fellBack").value(false));
    }

    @Test
    void routeReturns503WhenLocalFailsAndCloudIsNotConfigured() throws Exception {
        chatModel.respondWith(p -> {
            throw new IllegalStateException("connection refused");
        });

        mvc.perform(post("/api/route").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hello\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void healthEndpointReflectsTheTagsResponse() throws Exception {
        when(tagsClient.installedModels()).thenReturn(List.of("llama3.1:8b", "nomic-embed-text:latest"));

        mvc.perform(get("/actuator/health/ollama"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        when(tagsClient.installedModels()).thenReturn(List.of("llama3.1:8b"));

        mvc.perform(get("/actuator/health/ollama"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.details.missingModels[0]").value("nomic-embed-text"));
    }
}
