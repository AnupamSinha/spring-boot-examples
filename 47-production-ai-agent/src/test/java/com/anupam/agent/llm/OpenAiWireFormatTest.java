package com.anupam.agent.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.agent.metrics.AgentMetrics;
import com.anupam.agent.support.TestProps;
import com.anupam.agent.tool.OrderLookupTool;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.retry.policy.NeverRetryPolicy;
import org.springframework.retry.support.RetryTemplate;

/**
 * Runs the real {@link OpenAiChatModel} against a local stub HTTP server (loopback only, no
 * provider, no API key) to check two assumptions the scripted fake cannot check: that
 * {@code internalToolExecutionEnabled(false)} returns the tool request to the caller, and how real
 * HTTP errors are classified by {@link ResilientLlm}.
 */
class OpenAiWireFormatTest {

    private static final String TOOL_CALL_BODY = """
            {"id":"chatcmpl-1","object":"chat.completion","created":1,"model":"gpt-4o",
             "choices":[{"index":0,"finish_reason":"tool_calls","message":{"role":"assistant","content":null,
               "tool_calls":[{"id":"call_1","type":"function",
                 "function":{"name":"lookupOrder","arguments":"{\\"orderId\\":\\"48213\\"}"}}]}}],
             "usage":{"prompt_tokens":120,"completion_tokens":15,"total_tokens":135}}
            """;

    private HttpServer server;
    private final List<String> requestBodies = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private volatile String body = TOOL_CALL_BODY;

    @BeforeEach
    void startStub() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requestBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopStub() {
        server.stop(0);
    }

    private ResilientLlm llm() {
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .apiKey("test-key-not-real")
                .build();
        RetryTemplate noRetry = new RetryTemplate();
        noRetry.setRetryPolicy(new NeverRetryPolicy());
        OpenAiChatModel model = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(OpenAiChatOptions.builder().model("gpt-4o").build())
                .retryTemplate(noRetry)
                .build();
        return new ResilientLlm(ChatClient.builder(model).build(), TestProps.defaults(), d -> { },
                ThreadLocalRandom.current(), new AgentMetrics(new SimpleMeterRegistry()));
    }

    private Prompt prompt() {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("system"));
        messages.add(new UserMessage("Where is order 48213?"));
        return new Prompt(messages, ToolCallingChatOptions.builder()
                .toolCallbacks(ToolCallbacks.from(new OrderLookupTool(null)))
                .internalToolExecutionEnabled(false)
                .build());
    }

    @Test
    void toolRequestComesBackToTheCallerInsteadOfRunningInsideSpringAi() {
        ChatResponse response = llm().call(prompt());

        AssistantMessage out = response.getResult().getOutput();
        assertThat(out.hasToolCalls()).isTrue();
        assertThat(out.getToolCalls().get(0).name()).isEqualTo("lookupOrder");
        assertThat(out.getToolCalls().get(0).arguments()).isEqualTo("{\"orderId\":\"48213\"}");
        assertThat(response.getMetadata().getUsage().getPromptTokens()).isEqualTo(120);
        assertThat(response.getMetadata().getUsage().getCompletionTokens()).isEqualTo(15);
        // One HTTP request only: Spring AI did not run the tool and call the model again.
        assertThat(requestBodies).hasSize(1);
        assertThat(requestBodies.get(0)).contains("\"lookupOrder\"").contains("\"tools\"").contains("gpt-4o");
    }

    @Test
    void rateLimitResponseIsRetriedByTheAgentLayer() {
        status = 429;
        body = "{\"error\":{\"message\":\"slow down\"}}";

        assertThatThrownBy(() -> llm().call(prompt())).isInstanceOf(LlmUnavailableException.class)
                .satisfies(e -> assertThat(((LlmUnavailableException) e).isTransientFailure()).isTrue());
        assertThat(requestBodies).hasSize(TestProps.defaults().retry().maxAttempts());
    }

    @Test
    void serverErrorIsRetriedAndBadRequestIsNot() {
        status = 503;
        body = "{\"error\":{\"message\":\"overloaded\"}}";
        assertThatThrownBy(() -> llm().call(prompt())).isInstanceOf(LlmUnavailableException.class);
        assertThat(requestBodies).hasSize(TestProps.defaults().retry().maxAttempts());

        requestBodies.clear();
        status = 400;
        body = "{\"error\":{\"message\":\"bad request\"}}";
        assertThatThrownBy(() -> llm().call(prompt())).isInstanceOf(LlmUnavailableException.class)
                .satisfies(e -> assertThat(((LlmUnavailableException) e).isTransientFailure()).isFalse());
        assertThat(requestBodies).hasSize(1);
    }
}
