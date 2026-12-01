package com.anupam.replication.cutover;

import com.anupam.replication.routing.Database;
import java.time.Duration;

/**
 * Timeouts and slot names used by the {@link CutoverCoordinator}.
 *
 * @param drainTimeout        how long to wait for in-flight writes to finish
 * @param catchUpTimeout      how long to wait for the subscriber to confirm the final WAL position
 * @param pollInterval        pause between catch-up checks
 * @param verifyBeforeSwitch  whether to compare the databases before switching
 * @param forwardSlotName     slot on the SOURCE that the target subscribes with (used when leaving SOURCE)
 * @param reverseSlotName     slot on the TARGET that the source subscribes with (used when leaving TARGET);
 *                            blank means reverse replication is not set up and switching back is refused
 */
public record CutoverSettings(Duration drainTimeout, Duration catchUpTimeout, Duration pollInterval,
                              boolean verifyBeforeSwitch, String forwardSlotName, String reverseSlotName) {

    /**
     * Returns the slot whose confirmation proves the entering database has everything.
     *
     * @param departing the database being left, which is the publisher for this leg
     * @return the slot name, or null if none is configured for that direction
     */
    public String slotFor(Database departing) {
        String name = departing == Database.SOURCE ? forwardSlotName : reverseSlotName;
        return name == null || name.isBlank() ? null : name;
    }
}
