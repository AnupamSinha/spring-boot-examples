package com.anupam.ollama.tools;

import com.anupam.ollama.config.LlmProperties;
import com.anupam.ollama.error.LlmUnavailableException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.stereotype.Service;

/**
 * Answers order questions with tool calling. The request is pinned to the model from
 * {@code llm.tools.model}, which must support tools, even if the default chat model does not.
 */
@Service
public class OrderAssistant {

    private final ChatClient chatClient;
    private final OrderTools tools;
    private final String toolModel;

    /**
     * Creates the assistant.
     *
     * @param builder    the auto-configured chat client builder
     * @param tools      the tool object
     * @param properties application settings
     */
    public OrderAssistant(ChatClient.Builder builder, OrderTools tools, LlmProperties properties) {
        this.chatClient = builder
                .defaultSystem("Answer questions about orders. Always call the findOrder tool for order data. "
                        + "Never guess an order status.")
                .build();
        this.tools = tools;
        this.toolModel = properties.tools().model();
    }

    /**
     * Answers a question, letting the model call the order tool.
     *
     * @param question the user question
     * @return the model answer
     */
    public String ask(String question) {
        try {
            return chatClient.prompt()
                    .user(question)
                    .tools(tools)
                    .options(OllamaOptions.builder().model(toolModel).temperature(0.0).build())
                    .call()
                    .content();
        } catch (RuntimeException e) {
            throw new LlmUnavailableException("Tool calling request failed: " + e.getMessage(), e);
        }
    }
}
