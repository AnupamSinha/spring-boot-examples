package com.anupam.taskqueue.core;

/**
 * Task priority. Workers drain {@link #HIGH} before {@link #NORMAL} before {@link #LOW}.
 * Within one priority, tasks run in the order they became ready.
 *
 * @author Anupam
 */
public enum Priority {
    /** Served first. */
    HIGH,
    /** Default. */
    NORMAL,
    /** Served only when the other queues are empty. */
    LOW;

    /**
     * One-based position, used as a Lua array index.
     *
     * @return 1 for HIGH, 2 for NORMAL, 3 for LOW
     */
    public int slot() {
        return ordinal() + 1;
    }
}
