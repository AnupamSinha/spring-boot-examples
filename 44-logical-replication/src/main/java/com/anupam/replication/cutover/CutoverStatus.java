package com.anupam.replication.cutover;

import com.anupam.replication.routing.Database;

/**
 * What an operator sees about the switch.
 *
 * @param active          database serving reads and writes
 * @param phase           current phase
 * @param pendingTarget   database being switched to, null when steady
 * @param writeGateOpen   whether new writes are admitted
 * @param inFlightWrites  admitted writes that have not finished
 * @param lastOutcome     result of the most recent switch attempt
 */
public record CutoverStatus(Database active, CutoverPhase phase, Database pendingTarget, boolean writeGateOpen,
                            int inFlightWrites, String lastOutcome) {
}
