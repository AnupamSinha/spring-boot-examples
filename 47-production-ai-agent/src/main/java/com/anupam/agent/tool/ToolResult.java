package com.anupam.agent.tool;

/**
 * Result of one tool call, as fed back to the model.
 *
 * @param callId     id of the model's tool call
 * @param toolName   name the model used (may be unregistered)
 * @param outcome    how the call ended
 * @param output     result JSON or an error message
 * @param durationMs execution time in milliseconds
 */
public record ToolResult(String callId, String toolName, ToolOutcome outcome, String output, long durationMs) {

    /** True when the tool ran and succeeded. */
    public boolean success() {
        return outcome == ToolOutcome.SUCCESS;
    }
}
