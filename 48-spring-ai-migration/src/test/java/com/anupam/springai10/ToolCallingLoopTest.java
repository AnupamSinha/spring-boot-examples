package com.anupam.springai10;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.anupam.springai10.domain.OrderService;
import com.anupam.springai10.support.ScriptedChatModel;
import com.anupam.springai10.tools.OrderTools;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

/**
 * Tool registration and invocation through the real {@code ChatClient} and the real {@code @Tool} method.
 *
 * <p>The fake model asks for a tool call, the tool loop executes the annotated method, and the fake model
 * then answers from the tool result.
 */
class ToolCallingLoopTest {

    private ScriptedChatModel model;
    private final OrderTools tools = new OrderTools(new OrderService());

    @BeforeEach
    void setUp() {
        model = new ScriptedChatModel();
    }

    private static List<ToolCallback> callbacksOf(Prompt prompt) {
        return ((ToolCallingChatOptions) prompt.getOptions()).getToolCallbacks();
    }

    @Test
    void toolMethodIsConvertedToACallbackWithDescriptionAndSchema() {
        ToolCallback[] callbacks = ToolCallbacks.from(tools);

        assertThat(callbacks).hasSize(1);
        assertThat(callbacks[0].getToolDefinition().name()).isEqualTo("lookupOrder");
        assertThat(callbacks[0].getToolDefinition().description()).hasSizeGreaterThan(20);
        assertThat(callbacks[0].getToolDefinition().inputSchema())
                .contains("orderId")
                .contains("Order ID such as ORD-1042");
    }

    @Test
    void defaultToolsAreSentWithTheRequestAndInvokedInTheLoop() {
        model.callTool("lookupOrder", "{\"orderId\":\"ORD-1042\"}")
                .replyWith(prompt -> "Status seen by model: " + lastToolResponse(prompt));
        ChatClient client = ChatClient.builder(model).defaultTools(tools).build();

        String answer = client.prompt().user("Where is ORD-1042?").call().content();

        assertThat(model.prompts()).hasSize(2);
        assertThat(callbacksOf(model.prompts().get(0)))
                .extracting(cb -> cb.getToolDefinition().name())
                .containsExactly("lookupOrder");
        // The second call carries the real result of the @Tool method.
        assertThat(answer).contains("SHIPPED").contains("ORD-1042").contains("4599");
    }

    @Test
    void toolsPassedPerRequestWorkWithoutDefaults() {
        model.callTool("lookupOrder", "{\"orderId\":\"ORD-1043\"}")
                .replyWith(prompt -> lastToolResponse(prompt));
        ChatClient client = ChatClient.builder(model).build();

        String answer = client.prompt().user("Status of ORD-1043?").tools(tools).call().content();

        assertThat(answer).contains("PROCESSING");
    }

    @Test
    void toolsAreNotSentWhenNobodyRegistersThem() {
        model.reply("no tools here");
        ChatClient client = ChatClient.builder(model).build();

        client.prompt().user("hello").call().content();

        assertThat(callbacksOf(model.lastPrompt())).isEmpty();
    }

    @Test
    void unknownOrderIsReturnedAsNotFoundToTheModel() {
        model.callTool("lookupOrder", "{\"orderId\":\"ORD-9999\"}")
                .replyWith(prompt -> lastToolResponse(prompt));
        ChatClient client = ChatClient.builder(model).defaultTools(tools).build();

        assertThat(client.prompt().user("ORD-9999?").call().content()).contains("NOT_FOUND");
    }

    @Test
    void malformedOrderIdIsRejectedByTheToolAndTheErrorGoesBackToTheModel() {
        model.callTool("lookupOrder", "{\"orderId\":\"1; DROP TABLE\"}")
                .replyWith(prompt -> "tool said: " + lastToolResponse(prompt));
        ChatClient client = ChatClient.builder(model).defaultTools(tools).build();

        String answer = client.prompt().user("check").call().content();

        assertThat(answer).contains("Order ID must look like ORD-1042");
    }

    private static String lastToolResponse(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        Message last = messages.get(messages.size() - 1);
        assertThat(last).isInstanceOf(ToolResponseMessage.class);
        return ((ToolResponseMessage) last).getResponses().get(0).responseData();
    }
}
