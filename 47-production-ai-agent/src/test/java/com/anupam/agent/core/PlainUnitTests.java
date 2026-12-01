package com.anupam.agent.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.agent.approval.StoredMessage;
import com.anupam.agent.llm.ResilientLlm;
import com.anupam.agent.tool.ToolValidationException;
import com.anupam.agent.tool.OrderLookupTool;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.web.client.ResourceAccessException;

/** Small unit tests that need no Spring context. */
class PlainUnitTests {

    private final OrderLookupTool tool = new OrderLookupTool(null);
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void lookupToolRejectsBadArguments() throws Exception {
        assertThatThrownBy(() -> tool.validateArguments(mapper.readTree("{\"orderId\":\"1; DROP TABLE orders\"}")))
                .isInstanceOf(ToolValidationException.class).hasMessageContaining("number");
        assertThatThrownBy(() -> tool.validateArguments(mapper.readTree("{}")))
                .isInstanceOf(ToolValidationException.class).hasMessageContaining("required");
        assertThatThrownBy(() -> tool.validateArguments(mapper.readTree("{\"orderId\":\"\"}")))
                .isInstanceOf(ToolValidationException.class);
        assertThatThrownBy(() -> tool.validateArguments(mapper.readTree("{\"orderId\":\"1234567890123456789\"}")))
                .isInstanceOf(ToolValidationException.class);
        tool.validateArguments(mapper.readTree("{\"orderId\":48213}"));   // a JSON number is accepted
    }

    @Test
    void toolDefinitionIsGeneratedFromTheAnnotatedMethod() {
        var definition = tool.callback().getToolDefinition();

        assertThat(definition.name()).isEqualTo("lookupOrder");
        assertThat(definition.inputSchema()).contains("orderId").doesNotContain("toolContext");
    }

    @Test
    void transientClassification() {
        assertThat(ResilientLlm.isTransient(new TransientAiException("503 - x"))).isTrue();
        assertThat(ResilientLlm.isTransient(new ResourceAccessException("timeout"))).isTrue();
        assertThat(ResilientLlm.isTransient(new RuntimeException("wrapped", new TransientAiException("x")))).isTrue();
        assertThat(ResilientLlm.isTransient(new NonTransientAiException("429 - slow down"))).isTrue();
        assertThat(ResilientLlm.isTransient(new NonTransientAiException("408 - timeout"))).isTrue();
        assertThat(ResilientLlm.isTransient(new NonTransientAiException("400 - bad request"))).isFalse();
        assertThat(ResilientLlm.isTransient(new NonTransientAiException("401 - unauthorized"))).isFalse();
        assertThat(ResilientLlm.isTransient(new IllegalStateException("bug"))).isFalse();
    }

    @Test
    void storedMessagesRoundTripThroughJson() throws Exception {
        var messages = List.of(
                new UserMessage("hi"),
                new AssistantMessage("", Map.of(), List.of(new ToolCall("c1", "function", "lookupOrder", "{\"orderId\":\"1\"}"))),
                new ToolResponseMessage(List.of(new ToolResponseMessage.ToolResponse("c1", "lookupOrder", "<tool_result>x</tool_result>"))));

        String json = mapper.writeValueAsString(messages.stream().map(StoredMessage::from).toList());
        List<StoredMessage> back = mapper.readValue(json,
                mapper.getTypeFactory().constructCollectionType(List.class, StoredMessage.class));

        assertThat(back.get(0).toMessage()).isEqualTo(messages.get(0));
        assertThat(((AssistantMessage) back.get(1).toMessage()).getToolCalls())
                .containsExactly(new ToolCall("c1", "function", "lookupOrder", "{\"orderId\":\"1\"}"));
        assertThat(((ToolResponseMessage) back.get(2).toMessage()).getResponses().get(0).responseData())
                .isEqualTo("<tool_result>x</tool_result>");
    }
}
