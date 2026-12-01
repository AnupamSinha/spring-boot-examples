package com.anupam.agent.support;

import com.anupam.agent.core.AgentOrchestrator;
import com.anupam.agent.core.AgentRequest;
import com.anupam.agent.core.AgentResponse;
import com.anupam.agent.memory.ConversationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base class for tests that start the whole application with the scripted model. All subclasses
 * share one Spring context. The database is reset before every test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAgentConfig.class)
public abstract class AgentIntegrationTest {

    @Autowired
    protected ScriptedChatModel model;
    @Autowired
    protected RecordingSleeper sleeper;
    @Autowired
    protected AgentOrchestrator orchestrator;
    @Autowired
    protected ConversationRepository conversations;
    @Autowired
    protected JdbcTemplate jdbc;

    @BeforeEach
    void resetState() {
        model.reset();
        sleeper.reset();
        jdbc.update("DELETE FROM agent_tool_audit");
        jdbc.update("DELETE FROM agent_pending_action");
        jdbc.update("DELETE FROM SPRING_AI_CHAT_MEMORY");
        jdbc.update("DELETE FROM agent_conversation");
        jdbc.update("UPDATE orders SET status = 'PAID' WHERE id = 48214");
    }

    /** Sends a message as the given user in a fresh conversation. */
    protected AgentResponse chat(String user, String message) {
        return orchestrator.execute(new AgentRequest(user, conversations.create(user), message));
    }

    /** Sends a message in an existing conversation. */
    protected AgentResponse chat(String user, String conversationId, String message) {
        return orchestrator.execute(new AgentRequest(user, conversationId, message));
    }
}
