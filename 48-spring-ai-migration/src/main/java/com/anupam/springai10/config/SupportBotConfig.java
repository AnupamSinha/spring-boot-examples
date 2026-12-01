package com.anupam.springai10.config;

import com.anupam.springai10.advisor.TimingLoggingAdvisor;
import com.anupam.springai10.tools.OrderTools;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the Spring AI 1.0 GA building blocks of the support bot.
 *
 * <p>Each {@code ChatClient.Builder} injected here is a new prototype instance, so defaults set on one
 * client (system prompt, advisors, tools) do not leak into the others.
 */
@Configuration
public class SupportBotConfig {

    /** Qualifier of the client with memory and tools. */
    public static final String SUPPORT_CLIENT = "supportChatClient";

    /** Qualifier of the client that answers from policy documents. */
    public static final String POLICY_CLIENT = "policyChatClient";

    /** Qualifier of the client that produces structured output. */
    public static final String PLAIN_CLIENT = "plainChatClient";

    /**
     * Chat memory with a sliding window.
     *
     * <p>Milestone code used {@code new InMemoryChatMemory()}. In 1.0 GA {@code ChatMemory} decides
     * which messages to keep and a {@code ChatMemoryRepository} stores them. Spring AI auto-configures
     * both. This bean only exists to set the window size from {@code supportbot.memory.max-messages}.
     *
     * @param repository the auto-configured repository (in-memory unless a JDBC starter is present)
     * @param properties the application settings
     * @return the memory used by the support client
     */
    @Bean
    ChatMemory chatMemory(ChatMemoryRepository repository, SupportBotProperties properties) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(properties.memory().maxMessages())
                .build();
    }

    /**
     * In-memory vector store.
     *
     * <p>Vector stores are created with builders in 1.0 GA. {@code SimpleVectorStore} is meant for demos
     * and tests. Production code would use a store starter such as PGVector.
     *
     * @param embeddingModel the embedding model, previously called {@code EmbeddingClient}
     * @return the vector store
     */
    @Bean
    VectorStore vectorStore(EmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }

    /**
     * Client for the conversation: system prompt, logging, memory and the order tool.
     *
     * <p>The logging advisor has order 0 and the memory advisor uses its own very low default order, so
     * logging runs after memory and logs the prompt that includes the history.
     *
     * @param builder a fresh builder
     * @param memory the chat memory
     * @param orderTools the tools registered as defaults
     * @return the support client
     */
    @Bean(SUPPORT_CLIENT)
    ChatClient supportChatClient(ChatClient.Builder builder, ChatMemory memory, OrderTools orderTools) {
        return builder
                .defaultSystem("You are a support assistant for an order management system. "
                        + "Use the order tool for order status questions.")
                .defaultAdvisors(
                        new TimingLoggingAdvisor(0),
                        MessageChatMemoryAdvisor.builder(memory).build())
                .defaultTools(orderTools)
                .build();
    }

    /**
     * Client that answers from retrieved policy text.
     *
     * <p>{@code QuestionAnswerAdvisor} lives in the {@code spring-ai-advisors-vector-store} artifact and
     * in the package {@code org.springframework.ai.chat.client.advisor.vectorstore}.
     *
     * @param builder a fresh builder
     * @param vectorStore the vector store holding the policy chunks
     * @param properties the application settings
     * @return the policy client
     */
    @Bean(POLICY_CLIENT)
    ChatClient policyChatClient(ChatClient.Builder builder, VectorStore vectorStore,
            SupportBotProperties properties) {
        SearchRequest searchRequest = SearchRequest.builder()
                .topK(properties.rag().topK())
                .similarityThreshold(properties.rag().similarityThreshold())
                .build();
        return builder
                .defaultSystem("Answer using only the provided context. If it does not contain the answer, say so.")
                .defaultAdvisors(QuestionAnswerAdvisor.builder(vectorStore).searchRequest(searchRequest).build())
                .build();
    }

    /**
     * Client without memory or tools, used for structured output.
     *
     * @param builder a fresh builder
     * @return the plain client
     */
    @Bean(PLAIN_CLIENT)
    ChatClient plainChatClient(ChatClient.Builder builder) {
        return builder
                .defaultSystem("You triage customer support messages.")
                .build();
    }
}
