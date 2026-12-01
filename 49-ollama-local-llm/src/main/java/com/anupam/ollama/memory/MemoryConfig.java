package com.anupam.ollama.memory;

import com.anupam.ollama.config.LlmProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Memory configuration. Replaces Spring AI's default message-count window with a token-budget window.
 */
@Configuration
public class MemoryConfig {

    private static final Logger log = LoggerFactory.getLogger(MemoryConfig.class);

    /**
     * Builds the token-budget memory and checks that the budget fits the context window.
     *
     * @param repository the message store, in-memory unless another repository starter is added
     * @param properties application settings
     * @param numCtx     the configured context window in tokens
     * @param numPredict the configured answer limit in tokens
     * @return the chat memory
     * @throws IllegalStateException if history budget plus answer limit cannot fit the context window
     */
    @Bean
    public ChatMemory chatMemory(ChatMemoryRepository repository, LlmProperties properties,
                                 @Value("${spring.ai.ollama.chat.options.num-ctx:4096}") int numCtx,
                                 @Value("${spring.ai.ollama.chat.options.num-predict:512}") int numPredict) {
        int budget = properties.memory().tokenBudget();
        if (!fits(budget, numCtx, numPredict)) {
            throw new IllegalStateException("llm.memory.token-budget (" + budget + ") plus num-predict ("
                    + numPredict + ") must be smaller than num-ctx (" + numCtx + ")");
        }
        log.info("Conversation memory: {} history tokens, {} answer tokens, {} context tokens",
                budget, numPredict, numCtx);
        return new TokenBudgetChatMemory(repository, TokenEstimator.charsPerToken(), budget);
    }

    /**
     * Checks that history plus answer leave some room in the context window for the system prompt and the new
     * message.
     *
     * @param historyBudget estimated tokens of stored history
     * @param numCtx        context window in tokens
     * @param numPredict    answer limit in tokens
     * @return true if history and answer fit strictly inside the window
     */
    static boolean fits(int historyBudget, int numCtx, int numPredict) {
        return historyBudget + numPredict < numCtx;
    }
}
