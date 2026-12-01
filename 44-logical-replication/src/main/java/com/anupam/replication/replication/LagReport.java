package com.anupam.replication.replication;

import com.anupam.replication.routing.Database;

/**
 * Lag report for one slot.
 *
 * @param publisher  the database that was queried
 * @param slotName   the slot
 * @param assessment the verdict
 * @param sample     the raw reading, null if the slot does not exist
 */
public record LagReport(Database publisher, String slotName, LagAssessment assessment, LagSample sample) {
}
