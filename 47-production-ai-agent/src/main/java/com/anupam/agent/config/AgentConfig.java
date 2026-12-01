package com.anupam.agent.config;

import com.anupam.agent.llm.LlmMetricsAdvisor;
import com.anupam.agent.llm.Sleeper;
import java.time.Clock;
import java.util.random.RandomGenerator;
import javax.sql.DataSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.memory.repository.jdbc.HsqldbChatMemoryRepositoryDialect;
import org.springframework.ai.chat.memory.repository.jdbc.JdbcChatMemoryRepository;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the Spring AI pieces the agent core depends on. */
@Configuration
public class AgentConfig {

    /**
     * Builds the {@link ChatClient} over whichever {@link ChatModel} is present
     * (OpenAI in production, a scripted fake in tests).
     */
    @Bean
    public ChatClient agentChatClient(ChatModel chatModel, LlmMetricsAdvisor metricsAdvisor) {
        return ChatClient.builder(chatModel)
                .defaultAdvisors(metricsAdvisor)
                .build();
    }

    /**
     * JDBC-backed chat memory repository. The HSQLDB dialect SQL is used because Spring AI 1.0.x has
     * no H2 dialect and would otherwise fall back to the PostgreSQL dialect, whose quoted
     * lower-case column name does not match H2's upper-cased identifiers.
     */
    @Bean
    public ChatMemoryRepository chatMemoryRepository(JdbcTemplate jdbcTemplate, DataSource dataSource) {
        return JdbcChatMemoryRepository.builder()
                .jdbcTemplate(jdbcTemplate)
                .dialect(new HsqldbChatMemoryRepositoryDialect())
                .build();
    }

    /**
     * Window memory over the repository. The window is a backstop; the application trims earlier on a
     * user-message boundary (see {@code ConversationMemory}).
     */
    @Bean
    public ChatMemory chatMemory(ChatMemoryRepository repository, AgentProperties properties) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(properties.memory().maxMessages() * 2)
                .build();
    }

    /** Wall clock, replaceable in tests. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /** Source of retry jitter. */
    @Bean
    public RandomGenerator retryRandom() {
        return java.util.concurrent.ThreadLocalRandom.current();
    }

    /** Sleeps between retries. Tests replace it so they never wait. */
    @Bean
    public Sleeper sleeper() {
        return duration -> Thread.sleep(duration.toMillis());
    }
}
