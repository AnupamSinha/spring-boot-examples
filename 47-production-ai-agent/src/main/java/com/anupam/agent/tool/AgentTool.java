package com.anupam.agent.tool;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.ai.tool.ToolCallback;

/**
 * A tool the agent may call. The model-facing definition (name, description, JSON schema) comes
 * from a Spring AI {@link ToolCallback}; this interface adds what the orchestrator needs on top:
 * argument validation and the approval flag.
 */
public interface AgentTool {

    /** The tool name the model uses to call it. */
    String name();

    /** The Spring AI callback that carries the definition and executes the call. */
    ToolCallback callback();

    /**
     * Validates raw model-supplied arguments before anything runs.
     *
     * @throws ToolValidationException when the arguments are not acceptable
     */
    void validateArguments(JsonNode arguments);

    /** True for tools that change state. The orchestrator then asks a human before running them. */
    default boolean requiresApproval() {
        return false;
    }
}
