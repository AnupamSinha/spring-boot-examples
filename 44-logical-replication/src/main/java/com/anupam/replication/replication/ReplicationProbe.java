package com.anupam.replication.replication;

import com.anupam.replication.routing.Database;
import java.util.Optional;

/**
 * Reads replication state from the database that publishes. Implemented with JDBC in production and with
 * fakes in unit tests.
 */
public interface ReplicationProbe {

    /**
     * Reads the publisher's current WAL position.
     *
     * @param publisher the database that publishes
     * @return its current WAL LSN
     */
    Lsn currentLsn(Database publisher);

    /**
     * Reads one logical slot.
     *
     * @param publisher the database that publishes
     * @param slotName  the slot to read
     * @return the reading, or empty if the slot does not exist
     */
    Optional<LagSample> sample(Database publisher, String slotName);
}
