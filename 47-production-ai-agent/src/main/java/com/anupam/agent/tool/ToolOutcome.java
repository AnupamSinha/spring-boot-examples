package com.anupam.agent.tool;

/** How a tool call ended. The lower-cased name is used as a metric tag, so keep the set small. */
public enum ToolOutcome {
    /** The tool ran and returned a result. */
    SUCCESS,
    /** The tool ran and failed. */
    FAILURE,
    /** The arguments were rejected before the tool ran. */
    VALIDATION_REJECTED,
    /** The tool exceeded its timeout. */
    TIMEOUT,
    /** The model asked for a tool that is not registered. */
    UNKNOWN_TOOL,
    /** The call was a repeat of an identical earlier call and was not executed. */
    LOOP_BLOCKED,
    /** The call is waiting for a human decision and was not executed. */
    APPROVAL_PENDING,
    /** A human declined the call. */
    DECLINED
}
