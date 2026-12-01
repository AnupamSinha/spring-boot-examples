package com.anupam.replication.cutover;

/**
 * A switch was refused or failed before the active database changed. The gate is open again and the active
 * database is unchanged.
 */
public class CutoverException extends Exception {

    /**
     * Creates the exception.
     *
     * @param message why the switch did not happen
     */
    public CutoverException(String message) {
        super(message);
    }
}
