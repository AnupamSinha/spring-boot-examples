package com.anupam.replication.cutover;

import com.anupam.replication.replication.LagAssessment;
import com.anupam.replication.replication.LagInterpreter;
import com.anupam.replication.replication.LagSample;
import com.anupam.replication.replication.Lsn;
import com.anupam.replication.replication.ReplicationProbe;
import com.anupam.replication.replication.SequenceSynchronizer;
import com.anupam.replication.routing.Database;
import com.anupam.replication.verify.VerificationReport;
import com.anupam.replication.verify.VerificationService;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Performs an application-side switch of the active database.
 *
 * <p>Sequence: close the write gate, wait for in-flight writes, capture the publisher's WAL position, wait
 * until the subscriber has confirmed that position, synchronise sequences, optionally compare the two
 * databases, change the active database, reopen the gate. Any failure before the change abandons the switch,
 * leaves the active database as it was and reopens the gate.
 *
 * <p>It does not create or drop publications and subscriptions, and it does not set up reverse replication.
 * Without reverse replication, writes accepted by the new database after the switch exist only there.
 */
public class CutoverCoordinator {

    private static final String LOST = "lost";

    private final WriteGate gate;
    private final CutoverStateMachine machine;
    private final ReplicationProbe probe;
    private final SequenceSynchronizer sequences;
    private final VerificationService verification;
    private final LagInterpreter lagInterpreter;
    private final CutoverSettings settings;
    private final Clock clock;
    private final Sleeper sleeper;

    /**
     * Creates the coordinator.
     *
     * @param gate           the write gate (owns the active database)
     * @param machine        the state machine
     * @param probe          reads WAL positions and slots from the publisher
     * @param sequences      moves sequence positions between databases
     * @param verification   compares the two databases
     * @param lagInterpreter judges slot health while waiting
     * @param settings       timeouts and slot names
     * @param clock          time source for timeouts
     * @param sleeper        waiting between polls
     */
    public CutoverCoordinator(WriteGate gate, CutoverStateMachine machine, ReplicationProbe probe,
                              SequenceSynchronizer sequences, VerificationService verification,
                              LagInterpreter lagInterpreter, CutoverSettings settings, Clock clock, Sleeper sleeper) {
        this.gate = gate;
        this.machine = machine;
        this.probe = probe;
        this.sequences = sequences;
        this.verification = verification;
        this.lagInterpreter = lagInterpreter;
        this.settings = settings;
        this.clock = clock;
        this.sleeper = sleeper;
    }

    /**
     * Switches the active database. Blocks until the switch is finished or abandoned.
     *
     * @param target the database to make active
     * @return the status after the switch
     * @throws IllegalCutoverTransitionException if a switch is already running or target is already active
     * @throws CutoverException                  if the switch was abandoned; the active database is unchanged
     */
    public CutoverStatus switchTo(Database target) throws CutoverException {
        Database departing = machine.snapshot().active();
        machine.begin(target);
        try {
            String slot = settings.slotFor(departing);
            if (slot == null) {
                throw new CutoverException("No replication slot is configured for changes flowing out of "
                        + departing + ", so catch-up cannot be confirmed. Set up reverse replication first.");
            }
            gate.close();
            if (!gate.awaitDrained(settings.drainTimeout())) {
                throw new CutoverException("Writes in flight did not finish within " + settings.drainTimeout());
            }
            machine.drained();

            Lsn stopLsn = probe.currentLsn(departing);
            awaitCaughtUp(departing, slot, stopLsn);
            machine.caughtUp();

            sequences.synchronize(departing, target);
            if (settings.verifyBeforeSwitch()) {
                VerificationReport report = verification.verify();
                if (!report.consistent()) {
                    throw new CutoverException("Verification failed: " + report.summary());
                }
            }
            machine.verified();

            gate.switchTo(target);
            machine.complete();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            abandon("interrupted");
            throw new CutoverException("Interrupted; switch abandoned");
        } catch (CutoverException | RuntimeException e) {
            abandon(e.getMessage());
            throw e instanceof CutoverException ce ? ce : new CutoverException("Switch failed: " + e.getMessage());
        } finally {
            gate.open();
        }
        return status();
    }

    /**
     * Returns the current status.
     *
     * @return phase, active database and gate state
     */
    public CutoverStatus status() {
        CutoverSnapshot snapshot = machine.snapshot();
        return new CutoverStatus(snapshot.active(), snapshot.phase(), snapshot.pendingTarget(), gate.isOpen(),
                gate.inFlight(), snapshot.lastOutcome());
    }

    private void awaitCaughtUp(Database publisher, String slot, Lsn stopLsn)
            throws CutoverException, InterruptedException {
        Instant deadline = clock.instant().plus(settings.catchUpTimeout());
        while (true) {
            Optional<LagSample> sample = probe.sample(publisher, slot);
            if (sample.isEmpty()) {
                throw new CutoverException("Slot " + slot + " does not exist on " + publisher);
            }
            LagSample reading = sample.get();
            if (LOST.equals(reading.walStatus())) {
                LagAssessment assessment = lagInterpreter.assess(slot, reading);
                throw new CutoverException("Slot " + slot + " cannot be used: " + assessment.message());
            }
            if (reading.hasConfirmed(stopLsn)) {
                return;
            }
            if (!clock.instant().isBefore(deadline)) {
                throw new CutoverException("Subscriber did not confirm WAL position " + stopLsn + " within "
                        + settings.catchUpTimeout() + " (confirmed " + reading.confirmedFlushLsn()
                        + ", slot active=" + reading.active() + ")");
            }
            sleeper.sleep(settings.pollInterval());
        }
    }

    private void abandon(String reason) {
        if (machine.snapshot().phase() != CutoverPhase.STEADY) {
            machine.abort(reason);
        }
    }
}
