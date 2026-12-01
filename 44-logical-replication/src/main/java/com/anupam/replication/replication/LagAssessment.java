package com.anupam.replication.replication;

/**
 * Verdict on a replication slot.
 *
 * @param severity          OK, WARNING or CRITICAL
 * @param state             what was found
 * @param unconfirmedBytes  WAL after the position the subscriber confirmed
 * @param retainedBytes     WAL the slot keeps on the publisher
 * @param replayLagSeconds  replay lag from the walsender, null when unknown
 * @param message           explanation for an operator
 */
public record LagAssessment(Severity severity, State state, long unconfirmedBytes, long retainedBytes,
                            Double replayLagSeconds, String message) {

    /** How urgent the finding is. */
    public enum Severity { OK, WARNING, CRITICAL }

    /** What was found. */
    public enum State {
        /** Slot active and within limits. */
        HEALTHY,
        /** Subscriber is connected but behind. */
        LAGGING,
        /** No subscriber connected to the slot. */
        SLOT_INACTIVE,
        /** The slot retains more WAL than the limits allow, or is close to losing it. */
        WAL_RETENTION_HIGH,
        /** The required WAL is gone; the subscription must be rebuilt. */
        SLOT_LOST,
        /** The slot does not exist on the publisher. */
        SLOT_MISSING
    }
}
