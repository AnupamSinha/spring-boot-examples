package com.anupam.replication.cutover;

/** Thrown when a switch step is attempted in a phase where it is not allowed. */
public class IllegalCutoverTransitionException extends IllegalStateException {

    /**
     * Creates the exception.
     *
     * @param message what was attempted and why it is not allowed
     */
    public IllegalCutoverTransitionException(String message) {
        super(message);
    }
}
