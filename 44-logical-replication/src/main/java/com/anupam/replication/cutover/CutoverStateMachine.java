package com.anupam.replication.cutover;

import com.anupam.replication.routing.Database;

/**
 * The phases of a database switch and the transitions allowed between them. No I/O: the coordinator performs
 * the work and tells the machine when each step is done.
 *
 * <pre>
 * STEADY -begin-> DRAINING -drained-> CATCHING_UP -caughtUp-> VERIFYING -verified-> SWITCHING -complete-> STEADY
 *     ^                  \                 \                      \                    /
 *     +------------------+-----abort-------+----------------------+-------------------+  (active unchanged)
 * </pre>
 *
 * <p>The same machine serves a rollback: switching back is just {@code begin(SOURCE)} while TARGET is active.
 * All methods are synchronized, so concurrent callers see whole transitions only.
 */
public final class CutoverStateMachine {

    private Database active;
    private CutoverPhase phase = CutoverPhase.STEADY;
    private Database pendingTarget;
    private String lastOutcome = "no switch attempted yet";

    /**
     * Creates a machine in STEADY.
     *
     * @param initialActive the database that is active at start
     */
    public CutoverStateMachine(Database initialActive) {
        this.active = initialActive;
    }

    /**
     * Starts a switch.
     *
     * @param target the database to switch to
     * @throws IllegalCutoverTransitionException if a switch is already running or target is already active
     */
    public synchronized void begin(Database target) {
        if (phase != CutoverPhase.STEADY) {
            throw new IllegalCutoverTransitionException(
                    "A switch is already in progress (phase " + phase + ")");
        }
        if (target == active) {
            throw new IllegalCutoverTransitionException(target + " is already the active database");
        }
        pendingTarget = target;
        phase = CutoverPhase.DRAINING;
    }

    /** Records that no admitted write is in flight any more. */
    public synchronized void drained() {
        expect(CutoverPhase.DRAINING, "drained");
        phase = CutoverPhase.CATCHING_UP;
    }

    /** Records that the subscriber has confirmed everything the publisher wrote. */
    public synchronized void caughtUp() {
        expect(CutoverPhase.CATCHING_UP, "caughtUp");
        phase = CutoverPhase.VERIFYING;
    }

    /** Records that sequences were synchronised and verification passed (or was not required). */
    public synchronized void verified() {
        expect(CutoverPhase.VERIFYING, "verified");
        phase = CutoverPhase.SWITCHING;
    }

    /** Makes the pending target the active database and returns to STEADY. */
    public synchronized void complete() {
        expect(CutoverPhase.SWITCHING, "complete");
        active = pendingTarget;
        lastOutcome = "switched to " + active;
        pendingTarget = null;
        phase = CutoverPhase.STEADY;
    }

    /**
     * Abandons the switch. The active database does not change.
     *
     * @param reason why the switch was abandoned
     * @throws IllegalCutoverTransitionException if no switch is in progress
     */
    public synchronized void abort(String reason) {
        if (phase == CutoverPhase.STEADY) {
            throw new IllegalCutoverTransitionException("No switch in progress to abort");
        }
        lastOutcome = "aborted in " + phase + ": " + reason;
        pendingTarget = null;
        phase = CutoverPhase.STEADY;
    }

    /**
     * Returns a consistent view of the machine.
     *
     * @return the snapshot
     */
    public synchronized CutoverSnapshot snapshot() {
        return new CutoverSnapshot(active, phase, pendingTarget, lastOutcome);
    }

    private void expect(CutoverPhase expected, String step) {
        if (phase != expected) {
            throw new IllegalCutoverTransitionException(
                    "Cannot record '" + step + "' in phase " + phase + " (expected " + expected + ")");
        }
    }
}
