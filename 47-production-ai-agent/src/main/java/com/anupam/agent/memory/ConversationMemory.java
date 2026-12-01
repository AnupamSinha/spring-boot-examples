package com.anupam.agent.memory;

import com.anupam.agent.config.AgentProperties;
import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

/**
 * Conversation memory on top of Spring AI's {@link ChatMemory}, with trimming on a user-message
 * boundary.
 *
 * <p>Only the visible transcript is stored: the user message and the final assistant answer of each
 * turn. Intermediate tool-call and tool-response messages stay in the request and in the audit log.
 * The JDBC repository persists just text and message type, so it cannot store tool calls or their
 * ids, and a history that contained half of a tool exchange would be rejected by providers.
 */
@Service
public class ConversationMemory {

    private final ChatMemory chatMemory;
    private final int maxMessages;

    /** Creates the memory facade. */
    public ConversationMemory(ChatMemory chatMemory, AgentProperties properties) {
        this.chatMemory = chatMemory;
        this.maxMessages = properties.memory().maxMessages();
    }

    /** Loads the stored transcript of a conversation, oldest first. */
    public List<Message> load(String conversationId) {
        return new ArrayList<>(chatMemory.get(conversationId));
    }

    /** Appends one finished turn and trims the transcript to the configured size. */
    public void saveTurn(String conversationId, String userText, String answer) {
        chatMemory.add(conversationId, List.of(new UserMessage(userText), new AssistantMessage(answer)));
        List<Message> all = chatMemory.get(conversationId);
        List<Message> trimmed = trim(all, maxMessages);
        if (trimmed.size() != all.size()) {
            chatMemory.clear(conversationId);
            chatMemory.add(conversationId, trimmed);
        }
    }

    /** Deletes a conversation's transcript. */
    public void clear(String conversationId) {
        chatMemory.clear(conversationId);
    }

    /**
     * Keeps at most {@code max} of the most recent messages, starting on a user message so the kept
     * transcript never begins with an orphaned answer.
     */
    static List<Message> trim(List<Message> messages, int max) {
        if (messages.size() <= max) {
            return messages;
        }
        int start = messages.size() - max;
        while (start < messages.size() && !(messages.get(start) instanceof UserMessage)) {
            start++;
        }
        return new ArrayList<>(messages.subList(start, messages.size()));
    }
}
