package com.anupam.replication.cutover;

import com.anupam.replication.routing.Database;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Permission for one write to run against one database. The database is fixed when the permit is issued and
 * the gate cannot switch while a permit is outstanding. Close the permit when the write has finished.
 */
public final class WritePermit implements AutoCloseable {

    private final WriteGate gate;
    private final Database database;
    private final AtomicBoolean closed = new AtomicBoolean();

    WritePermit(WriteGate gate, Database database) {
        this.gate = gate;
        this.database = database;
    }

    /**
     * Returns the database this write must use.
     *
     * @return the database fixed at admission
     */
    public Database database() {
        return database;
    }

    /** Releases the permit. Calling it more than once has no further effect. */
    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            gate.release();
        }
    }
}
