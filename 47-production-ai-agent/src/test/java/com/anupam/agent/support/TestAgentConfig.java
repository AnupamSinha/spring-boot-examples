package com.anupam.agent.support;

import com.anupam.agent.llm.Sleeper;
import com.anupam.agent.tool.AgentTool;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Test wiring: a scripted model, a sleeper that does not sleep, and a slow tool. */
@TestConfiguration
public class TestAgentConfig {

    /** The fake model the agent talks to in tests. */
    @Bean
    public ScriptedChatModel scriptedChatModel() {
        return new ScriptedChatModel();
    }

    /** Replaces the real sleeper so retry tests run instantly. */
    @Bean
    @Primary
    public RecordingSleeper recordingSleeper() {
        return new RecordingSleeper();
    }

    /** A tool that always exceeds the test timeout. */
    @Bean
    public AgentTool slowTool() {
        return new SlowTool();
    }
}
