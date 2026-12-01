package com.anupam.replication.replication;

/**
 * Limits that turn a {@link LagSample} into a verdict.
 *
 * @param warnUnconfirmedBytes   unconfirmed WAL above this is reported as lagging
 * @param warnRetainedBytes      WAL retained for the slot above this is a warning
 * @param criticalRetainedBytes  WAL retained for the slot above this is critical
 */
public record LagThresholds(long warnUnconfirmedBytes, long warnRetainedBytes, long criticalRetainedBytes) {
}
