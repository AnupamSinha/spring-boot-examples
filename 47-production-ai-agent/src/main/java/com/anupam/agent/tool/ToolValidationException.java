package com.anupam.agent.tool;

/** Thrown when model-supplied tool arguments are invalid. The message is fed back to the model. */
public class ToolValidationException extends RuntimeException {

    /** Creates the exception with a message the model can act on. */
    public ToolValidationException(String message) {
        super(message);
    }
}
