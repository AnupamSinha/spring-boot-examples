package com.anupam.agent.support;

import com.anupam.agent.tool.AbstractAgentTool;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.ai.tool.annotation.Tool;

/** Test-only tool that sleeps far longer than the test timeout. */
public class SlowTool extends AbstractAgentTool {

    /** Sleeps five seconds, or until interrupted by the timeout. */
    @Tool(name = "slowReport", description = "A report that takes a long time to build.")
    public String slowReport() throws InterruptedException {
        Thread.sleep(5_000);
        return "done";
    }

    @Override
    public void validateArguments(JsonNode arguments) {
        // no arguments
    }
}
