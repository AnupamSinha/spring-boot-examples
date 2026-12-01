package com.anupam.ollama.health;

/**
 * Thrown by the startup check when Ollama is unreachable or a required model is not installed. A failure
 * analyzer turns it into a short startup report instead of a stack trace.
 */
public class ModelCheckException extends IllegalStateException {

    /**
     * Creates the exception.
     *
     * @param message what is wrong and the commands that fix it
     */
    public ModelCheckException(String message) {
        super(message);
    }
}
