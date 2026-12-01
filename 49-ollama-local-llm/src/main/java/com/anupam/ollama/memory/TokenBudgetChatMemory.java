package com.anupam.ollama.memory;

import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;

/**
 * Chat memory that trims history to an estimated token budget instead of a message count.
 * <p>
 * A count window is a poor fit for small context windows because message length varies a lot. This memory
 * drops the oldest user and assistant messages until the estimate fits. System messages are always kept, the
 * newest message is always kept, and history never starts with an assistant message.
 * <p>
 * The budget covers stored history only. The caller must leave room for the system prompt, the new user
 * message and the generated answer inside the model's {@code num_ctx}.
 */
public final class TokenBudgetChatMemory implements ChatMemory {

    private final ChatMemoryRepository repository;
    private final TokenEstimator estimator;
    private final int tokenBudget;

    /**
     * Creates the memory.
     *
     * @param repository  where messages are stored
     * @param estimator   the token estimator
     * @param tokenBudget the maximum estimated tokens of stored history, must be positive
     */
    public TokenBudgetChatMemory(ChatMemoryRepository repository, TokenEstimator estimator, int tokenBudget) {
        if (tokenBudget <= 0) {
            throw new IllegalArgumentException("tokenBudget must be positive");
        }
        this.repository = repository;
        this.estimator = estimator;
        this.tokenBudget = tokenBudget;
    }

    @Override
    public synchronized void add(String conversationId, List<Message> messages) {
        List<Message> all = new ArrayList<>(repository.findByConversationId(conversationId));
        all.addAll(messages);
        repository.saveAll(conversationId, trim(all));
    }

    @Override
    public List<Message> get(String conversationId) {
        return repository.findByConversationId(conversationId);
    }

    @Override
    public void clear(String conversationId) {
        repository.deleteByConversationId(conversationId);
    }

    /**
     * Trims a message list to the budget.
     *
     * @param messages all messages in order
     * @return system messages followed by the newest user and assistant messages that fit
     */
    List<Message> trim(List<Message> messages) {
        List<Message> system = new ArrayList<>();
        List<Message> rest = new ArrayList<>();
        for (Message m : messages) {
            (m.getMessageType() == MessageType.SYSTEM ? system : rest).add(m);
        }
        int total = system.stream().mapToInt(estimator::estimate).sum()
                + rest.stream().mapToInt(estimator::estimate).sum();
        while (total > tokenBudget && rest.size() > 1) {
            total -= estimator.estimate(rest.remove(0));
        }
        while (rest.size() > 1 && rest.get(0).getMessageType() == MessageType.ASSISTANT) {
            rest.remove(0);
        }
        List<Message> result = new ArrayList<>(system);
        result.addAll(rest);
        return result;
    }
}
