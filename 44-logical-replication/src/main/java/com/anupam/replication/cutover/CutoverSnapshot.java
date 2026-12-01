package com.anupam.replication.cutover;

import com.anupam.replication.routing.Database;

/**
 * Consistent view of the state machine.
 *
 * @param active        the database that is active
 * @param phase         current phase
 * @param pendingTarget the database being switched to, null in STEADY
 * @param lastOutcome   result of the most recent switch attempt, for operators
 */
public record CutoverSnapshot(Database active, CutoverPhase phase, Database pendingTarget, String lastOutcome) {
}
