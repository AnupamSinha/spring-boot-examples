package com.anupam.replication.cutover;

import com.anupam.replication.routing.Database;
import com.anupam.replication.routing.DatabaseContext;
import java.time.Duration;
import java.util.function.Function;

/**
 * Runs application writes inside the write gate: takes a permit, pins the thread to the permitted database
 * so the routing DataSource uses it, runs the work, and releases the permit.
 */
public class WriteExecutor {

    private final WriteGate gate;
    private final Duration maxWait;

    /**
     * Creates the executor.
     *
     * @param gate    the write gate
     * @param maxWait how long a write waits for a paused gate before giving up
     */
    public WriteExecutor(WriteGate gate, Duration maxWait) {
        this.gate = gate;
        this.maxWait = maxWait;
    }

    /**
     * Runs a write against the database the gate permits.
     *
     * @param work the write; receives the database it must use
     * @param <T>  result type
     * @return the result of the work
     * @throws WritePausedException if the gate stayed closed for the whole wait or the thread was interrupted
     */
    public <T> T execute(Function<Database, T> work) {
        WritePermit permit;
        try {
            permit = gate.enter(maxWait);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new WritePausedException("Interrupted while waiting for the write gate");
        }
        try (permit) {
            return DatabaseContext.callOn(permit.database(), () -> work.apply(permit.database()));
        }
    }
}
