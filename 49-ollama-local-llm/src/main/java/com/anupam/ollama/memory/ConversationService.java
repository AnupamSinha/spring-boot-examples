package com.anupam.ollama.memory;

import com.anupam.ollama.error.LlmUnavailableException;
import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Service;

/**
 * Multi-turn chat backed by a {@link ChatMemory}.
 */
@Service
public class ConversationService {

    /**
     * One stored message.
     *
     * @param role the message role, for example USER or ASSISTANT
     * @param text the message text
     */
    public record StoredMessage(String role, String text) {
    }

    private final ChatClient chatClient;
    private final ChatMemory memory;

    /**
     * Creates the service.
     *
     * @param builder the auto-configured chat client builder
     * @param memory  the conversation memory
     */
    public ConversationService(ChatClient.Builder builder, ChatMemory memory) {
        this.memory = memory;
        this.chatClient = builder
                .defaultSystem("You are a helpful assistant. Be concise.")
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(memory).build())
                .build();
    }

    /**
     * Sends a message in a conversation.
     *
     * @param conversationId the conversation id
     * @param message        the user message
     * @return the model reply
     */
    public String reply(String conversationId, String message) {
        try {
            return chatClient.prompt()
                    .user(message)
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                    .call()
                    .content();
        } catch (RuntimeException e) {
            throw new LlmUnavailableException("Local model call failed: " + e.getMessage(), e);
        }
    }

    /**
     * Returns the stored messages of a conversation.
     *
     * @param conversationId the conversation id
     * @return stored messages, oldest first
     */
    public List<StoredMessage> history(String conversationId) {
        return memory.get(conversationId).stream()
                .map(m -> new StoredMessage(m.getMessageType().name(), m.getText()))
                .toList();
    }

    /**
     * Deletes a conversation.
     *
     * @param conversationId the conversation id
     */
    public void clear(String conversationId) {
        memory.clear(conversationId);
    }
}
