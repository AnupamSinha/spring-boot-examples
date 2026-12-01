package com.anupam.agent.tool;

/** Thrown by a tool when it cannot do what was asked. The message is fed back to the model. */
public class ToolFailureException extends RuntimeException {

    /** Creates the exception with a message safe to show the model. */
    public ToolFailureException(String message) {
        super(message);
    }

    /** Creates the exception with a cause. */
    public ToolFailureException(String message, Throwable cause) {
        super(message, cause);
    }
}
