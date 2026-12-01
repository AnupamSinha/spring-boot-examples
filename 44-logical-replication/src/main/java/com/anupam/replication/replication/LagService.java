package com.anupam.replication.replication;

import com.anupam.replication.routing.Database;

/**
 * Reads a slot from the publisher and attaches the verdict of the {@link LagInterpreter}.
 */
public class LagService {

    private final ReplicationProbe probe;
    private final LagInterpreter interpreter;

    /**
     * Creates the service.
     *
     * @param probe       reads the publisher
     * @param interpreter judges the reading
     */
    public LagService(ReplicationProbe probe, LagInterpreter interpreter) {
        this.probe = probe;
        this.interpreter = interpreter;
    }

    /**
     * Builds a report for one slot.
     *
     * @param publisher the database that publishes
     * @param slotName  the slot to look at
     * @return the report; a missing slot is reported as SLOT_MISSING rather than as an error
     */
    public LagReport report(Database publisher, String slotName) {
        LagSample sample = probe.sample(publisher, slotName).orElse(null);
        return new LagReport(publisher, slotName, interpreter.assess(slotName, sample), sample);
    }
}
