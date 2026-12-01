package com.anupam.agent.support;

import com.anupam.agent.config.AgentProperties;
import java.time.Duration;

/** Builds {@link AgentProperties} for plain unit tests. */
public final class TestProps {

    private TestProps() {
    }

    /** Defaults matching the main application.yml. */
    public static AgentProperties defaults() {
        return new AgentProperties(10, 0.50, 50_000, 10_000, 4_000, 1, Duration.ofSeconds(10),
                new AgentProperties.Pricing(2.50, 10.00),
                new AgentProperties.Memory(50),
                new AgentProperties.Approval(Duration.ofMinutes(15)),
                new AgentProperties.Retry(3, Duration.ofMillis(500), Duration.ofSeconds(8)));
    }
}
