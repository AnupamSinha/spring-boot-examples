package com.anupam.replication.routing;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Pins the current thread to one database. A write that was admitted by the write gate while SOURCE was
 * active is pinned to SOURCE until it finishes, even if the active database changes meanwhile (the gate does
 * not let that happen while writes are in flight, this is the second line of defence).
 */
public final class DatabaseContext {

    private static final ThreadLocal<Database> PINNED = new ThreadLocal<>();

    private DatabaseContext() {
    }

    /**
     * Returns the database this thread is pinned to.
     *
     * @return the pinned database, or empty when the thread is not pinned
     */
    public static Optional<Database> pinned() {
        return Optional.ofNullable(PINNED.get());
    }

    /**
     * Runs the work with this thread pinned to the given database and restores the previous pin afterwards.
     *
     * @param database the database to pin to
     * @param work     the work to run
     * @param <T>      result type
     * @return the result of the work
     */
    public static <T> T callOn(Database database, Supplier<T> work) {
        Database previous = PINNED.get();
        PINNED.set(database);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                PINNED.remove();
            } else {
                PINNED.set(previous);
            }
        }
    }
}
