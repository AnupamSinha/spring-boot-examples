package com.anupam.replication.replication;

import com.anupam.replication.replication.LagAssessment.Severity;
import com.anupam.replication.replication.LagAssessment.State;

/**
 * Turns a slot reading into a verdict. Pure logic, no database access.
 *
 * <p>Checks run from the most serious finding to the least, and the first match wins: missing slot, lost
 * slot, inactive slot, WAL about to be lost or retained beyond the limits, lagging subscriber, healthy.
 */
public class LagInterpreter {

    private static final String LOST = "lost";
    private static final String UNRESERVED = "unreserved";

    private final LagThresholds thresholds;

    /**
     * Creates the interpreter.
     *
     * @param thresholds the limits to apply
     */
    public LagInterpreter(LagThresholds thresholds) {
        this.thresholds = thresholds;
    }

    /**
     * Assesses a slot reading.
     *
     * @param slotName the slot that was looked up (used in messages)
     * @param sample   the reading, or null if the slot does not exist
     * @return the verdict
     */
    public LagAssessment assess(String slotName, LagSample sample) {
        if (sample == null) {
            return new LagAssessment(Severity.CRITICAL, State.SLOT_MISSING, 0, 0, null,
                    "No logical slot named " + slotName + " on the publisher. The subscription was dropped or never created.");
        }
        long unconfirmed = sample.unconfirmedBytes();
        long retained = sample.retainedBytes();
        Double lag = sample.replayLagSeconds();

        if (LOST.equals(sample.walStatus())) {
            return new LagAssessment(Severity.CRITICAL, State.SLOT_LOST, unconfirmed, retained, lag,
                    "The WAL this slot needs has been removed. The subscription cannot catch up and must be rebuilt.");
        }
        if (!sample.active()) {
            Severity severity = retained >= thresholds.criticalRetainedBytes() ? Severity.CRITICAL : Severity.WARNING;
            return new LagAssessment(severity, State.SLOT_INACTIVE, unconfirmed, retained, lag,
                    "No subscriber is connected, so the publisher keeps " + retained
                            + " bytes of WAL for this slot and keeps growing it.");
        }
        if (UNRESERVED.equals(sample.walStatus())) {
            return new LagAssessment(Severity.CRITICAL, State.WAL_RETENTION_HIGH, unconfirmed, retained, lag,
                    "The slot no longer holds all the WAL it needs (wal_status unreserved); it is close to being lost.");
        }
        if (retained >= thresholds.criticalRetainedBytes()) {
            return new LagAssessment(Severity.CRITICAL, State.WAL_RETENTION_HIGH, unconfirmed, retained, lag,
                    "The slot retains " + retained + " bytes of WAL, above the critical limit of "
                            + thresholds.criticalRetainedBytes() + ".");
        }
        if (retained >= thresholds.warnRetainedBytes()) {
            return new LagAssessment(Severity.WARNING, State.WAL_RETENTION_HIGH, unconfirmed, retained, lag,
                    "The slot retains " + retained + " bytes of WAL, above the warning limit of "
                            + thresholds.warnRetainedBytes() + ".");
        }
        if (unconfirmed >= thresholds.warnUnconfirmedBytes()) {
            return new LagAssessment(Severity.WARNING, State.LAGGING, unconfirmed, retained, lag,
                    "The subscriber has not confirmed " + unconfirmed + " bytes of WAL.");
        }
        return new LagAssessment(Severity.OK, State.HEALTHY, unconfirmed, retained, lag,
                "Subscriber connected and within limits.");
    }
}
