package com.anupam.springai10.service;

import java.util.Optional;

import com.anupam.springai10.config.SupportBotConfig;
import com.anupam.springai10.dto.TicketSummary;
import com.fasterxml.jackson.core.JsonProcessingException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * The support bot: conversation with memory and tools, structured triage, and policy questions.
 *
 * <p>Compared with milestone-era code, the service no longer manages message lists or function
 * callbacks. Memory, tools and retrieval are configured on the clients in {@code SupportBotConfig}.
 */
@Service
public class SupportBot {

    private static final Logger log = LoggerFactory.getLogger(SupportBot.class);
    private static final int MAX_STRUCTURED_ATTEMPTS = 2;

    private final ChatClient supportClient;
    private final ChatClient policyClient;
    private final ChatClient plainClient;

    /**
     * Creates the bot. Several {@code ChatClient} beans exist, so every injection point is qualified.
     *
     * @param supportClient client with memory and tools
     * @param policyClient client with the retrieval advisor
     * @param plainClient client for structured output
     */
    public SupportBot(
            @Qualifier(SupportBotConfig.SUPPORT_CLIENT) ChatClient supportClient,
            @Qualifier(SupportBotConfig.POLICY_CLIENT) ChatClient policyClient,
            @Qualifier(SupportBotConfig.PLAIN_CLIENT) ChatClient plainClient) {
        this.supportClient = supportClient;
        this.policyClient = policyClient;
        this.plainClient = plainClient;
    }

    /**
     * Answers one customer message inside a conversation.
     *
     * <p>The conversation ID scopes the stored history. It is passed on every call through
     * {@link ChatMemory#CONVERSATION_ID}. On 1.0.0 an omitted ID silently falls back to one shared
     * {@code "default"} conversation. Later 1.0.x patch releases (1.0.7 and newer) throw instead. Passing
     * the ID on every call is correct on both.
     *
     * @param conversationId the conversation ID, derived on the server
     * @param question the customer message
     * @return the model answer
     */
    public String ask(String conversationId, String question) {
        return supportClient.prompt()
                .user(question)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call()
                .content();
    }

    /**
     * Summarises a customer message into a {@link TicketSummary}.
     *
     * <p>The model may return text that does not parse. Only parse failures are retried, at most once,
     * because every retry costs tokens. Other failures such as authentication or rate limit errors
     * propagate to the caller.
     *
     * @param text the customer message
     * @return the summary, or empty if the model reply could not be parsed
     */
    public Optional<TicketSummary> summarize(String text) {
        for (int attempt = 1; attempt <= MAX_STRUCTURED_ATTEMPTS; attempt++) {
            try {
                return Optional.ofNullable(plainClient.prompt()
                        .user("Summarize this customer message: " + text)
                        .call()
                        .entity(TicketSummary.class));
            }
            catch (RuntimeException ex) {
                if (!isParseFailure(ex)) {
                    throw ex;
                }
                log.warn("Structured output did not parse on attempt {}", attempt);
            }
        }
        return Optional.empty();
    }

    /**
     * Answers a policy question from retrieved policy chunks.
     *
     * @param question the policy question
     * @return the model answer
     */
    public String answerPolicyQuestion(String question) {
        return policyClient.prompt().user(question).call().content();
    }

    private static boolean isParseFailure(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof JsonProcessingException) {
                return true;
            }
        }
        return false;
    }
}
