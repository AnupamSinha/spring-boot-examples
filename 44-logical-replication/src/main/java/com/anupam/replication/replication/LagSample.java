package com.anupam.replication.replication;

/**
 * One reading of a logical replication slot on the publishing server.
 *
 * @param slotName           name of the slot
 * @param active             true if a subscriber is connected and streaming
 * @param walStatus          reserved, extended, unreserved or lost; null if the slot has never reserved WAL
 * @param currentLsn         the server's current WAL position when the sample was taken
 * @param restartLsn         the oldest WAL the slot still needs; null if never reserved
 * @param confirmedFlushLsn  the position the subscriber confirmed; null if it never confirmed anything
 * @param replayLagSeconds   replay lag reported by the walsender, or null when unknown
 */
public record LagSample(String slotName, boolean active, String walStatus, Lsn currentLsn, Lsn restartLsn,
                        Lsn confirmedFlushLsn, Double replayLagSeconds) {

    /**
     * Returns the WAL written after the position the subscriber last confirmed. This is not always zero on an
     * idle server, because the server also writes WAL that no publication contains.
     *
     * @return bytes between the confirmed position and the current position, 0 if unknown
     */
    public long unconfirmedBytes() {
        return confirmedFlushLsn == null ? 0L : Lsn.bytesBetween(currentLsn, confirmedFlushLsn);
    }

    /**
     * Returns the WAL the slot forces the server to keep.
     *
     * @return bytes between the restart position and the current position, 0 if unknown
     */
    public long retainedBytes() {
        return restartLsn == null ? 0L : Lsn.bytesBetween(currentLsn, restartLsn);
    }

    /**
     * Returns whether the subscriber has confirmed everything up to the given position.
     *
     * @param lsn the position to compare against
     * @return true if the slot is active and its confirmed position is at or beyond lsn
     */
    public boolean hasConfirmed(Lsn lsn) {
        return active && confirmedFlushLsn != null && confirmedFlushLsn.compareTo(lsn) >= 0;
    }
}
