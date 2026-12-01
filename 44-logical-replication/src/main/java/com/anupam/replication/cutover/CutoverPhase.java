package com.anupam.replication.cutover;

/** Phases of a database switch, in the order they are visited. */
public enum CutoverPhase {

    /** No switch in progress; writes flow to the active database. */
    STEADY,

    /** Gate closed, waiting for writes already admitted to finish. */
    DRAINING,

    /** No writes in flight; waiting for the subscriber to confirm everything the publisher wrote. */
    CATCHING_UP,

    /** Replication has caught up; sequences are synchronised and the two databases are compared. */
    VERIFYING,

    /** All checks passed; the active database is about to change. */
    SWITCHING
}
