package com.anupam.agent.core;

/** How an agent request ended. The controller maps each value to an HTTP status. */
public enum AgentStatus {
    /** The model produced a final answer. */
    SUCCESS,
    /** An input guardrail rejected the message. */
    BLOCKED,
    /** A state-changing tool is waiting for a human decision. */
    APPROVAL_REQUIRED,
    /** The per-request token or cost budget was reached. */
    COST_LIMITED,
    /** The iteration cap was reached without a final answer. */
    MAX_ITERATIONS,
    /** The model kept repeating an identical tool call. */
    LOOP_DETECTED,
    /** The model could not be reached, or failed permanently. */
    UNAVAILABLE
}
