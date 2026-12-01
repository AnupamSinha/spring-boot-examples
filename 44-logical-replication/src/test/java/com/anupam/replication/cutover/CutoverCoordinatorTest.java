package com.anupam.replication.cutover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.replication.replication.LagInterpreter;
import com.anupam.replication.replication.LagSample;
import com.anupam.replication.replication.LagThresholds;
import com.anupam.replication.replication.Lsn;
import com.anupam.replication.replication.SequenceSynchronizer;
import com.anupam.replication.routing.Database;
import com.anupam.replication.testing.FakeDigestReader;
import com.anupam.replication.testing.FakeProbe;
import com.anupam.replication.testing.MutableClock;
import com.anupam.replication.verify.TableSpec;
import com.anupam.replication.verify.VerificationService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CutoverCoordinatorTest {

    private static final String FORWARD = "sub_migrate_slot";
    private static final String REVERSE = "sub_rollback_slot";
    private static final String STOP = "0/5000";

    private final MutableClock clock = new MutableClock();
    private final List<String> sequenceCalls = new ArrayList<>();
    private WriteGate gate;
    private CutoverStateMachine machine;
    private FakeProbe probe;
    private FakeDigestReader source;
    private FakeDigestReader target;
    private boolean failSequences;

    @BeforeEach
    void setUp() {
        gate = new WriteGate(Database.SOURCE);
        machine = new CutoverStateMachine(Database.SOURCE);
        probe = new FakeProbe(Lsn.parse(STOP));
        source = new FakeDigestReader().with("public.orders", 10, "123");
        target = new FakeDigestReader().with("public.orders", 10, "123");
    }

    private CutoverCoordinator coordinator(boolean verify, String reverseSlot) {
        SequenceSynchronizer sequences = (from, to) -> {
            if (failSequences) {
                throw new IllegalStateException("sequence sync broke");
            }
            sequenceCalls.add(from + "->" + to);
            return List.of();
        };
        VerificationService verification = new VerificationService(source, target, List.of(TableSpec.parse("orders")));
        CutoverSettings settings = new CutoverSettings(Duration.ofMillis(50), Duration.ofSeconds(10),
                Duration.ofSeconds(1), verify, FORWARD, reverseSlot);
        LagInterpreter interpreter = new LagInterpreter(new LagThresholds(1_000, 1_000_000, 5_000_000));
        return new CutoverCoordinator(gate, machine, probe, sequences, verification, interpreter, settings, clock,
                duration -> clock.advance(duration));
    }

    @Test
    void switchesAfterTheSubscriberConfirmsTheFinalPosition() throws Exception {
        probe.queue(FORWARD, Optional.of(FakeProbe.active(FORWARD, STOP, "0/4000")))
                .queue(FORWARD, Optional.of(FakeProbe.active(FORWARD, STOP, "0/4800")))
                .queue(FORWARD, Optional.of(FakeProbe.active(FORWARD, STOP, STOP)));

        CutoverStatus status = coordinator(true, REVERSE).switchTo(Database.TARGET);

        assertThat(status.active()).isEqualTo(Database.TARGET);
        assertThat(status.phase()).isEqualTo(CutoverPhase.STEADY);
        assertThat(status.writeGateOpen()).isTrue();
        assertThat(gate.active()).isEqualTo(Database.TARGET);
        assertThat(probe.samples()).isEqualTo(3);
        assertThat(sequenceCalls).containsExactly("SOURCE->TARGET");
    }

    @Test
    void doesNotSwitchWhenTheSubscriberNeverCatchesUp() {
        probe.queue(FORWARD, Optional.of(FakeProbe.active(FORWARD, STOP, "0/4000")));

        assertThatThrownBy(() -> coordinator(true, REVERSE).switchTo(Database.TARGET))
                .isInstanceOf(CutoverException.class)
                .hasMessageContaining("did not confirm");

        assertUnchanged();
        assertThat(sequenceCalls).isEmpty();
    }

    @Test
    void doesNotSwitchWhenTheSlotHasNoSubscriberConnected() {
        LagSample inactive = new LagSample(FORWARD, false, "reserved", Lsn.parse(STOP), Lsn.parse("0/1000"),
                Lsn.parse(STOP), null);
        probe.queue(FORWARD, Optional.of(inactive));

        assertThatThrownBy(() -> coordinator(true, REVERSE).switchTo(Database.TARGET))
                .isInstanceOf(CutoverException.class);

        assertUnchanged();
    }

    @Test
    void doesNotSwitchWhenTheSlotIsMissing() {
        probe.queue(FORWARD, Optional.empty());

        assertThatThrownBy(() -> coordinator(true, REVERSE).switchTo(Database.TARGET))
                .isInstanceOf(CutoverException.class)
                .hasMessageContaining("does not exist");

        assertUnchanged();
    }

    @Test
    void doesNotSwitchWhenTheSlotIsLost() {
        probe.queue(FORWARD, Optional.of(new LagSample(FORWARD, true, "lost", Lsn.parse(STOP), Lsn.parse("0/1000"),
                Lsn.parse(STOP), null)));

        assertThatThrownBy(() -> coordinator(true, REVERSE).switchTo(Database.TARGET))
                .isInstanceOf(CutoverException.class)
                .hasMessageContaining("cannot be used");

        assertUnchanged();
    }

    @Test
    void doesNotSwitchWhenTheDatabasesDiffer() {
        probe.queue(FORWARD, Optional.of(FakeProbe.active(FORWARD, STOP, STOP)));
        target.with("public.orders", 9, "123");

        assertThatThrownBy(() -> coordinator(true, REVERSE).switchTo(Database.TARGET))
                .isInstanceOf(CutoverException.class)
                .hasMessageContaining("Verification failed")
                .hasMessageContaining("ROW_COUNT_MISMATCH");

        assertUnchanged();
    }

    @Test
    void skipsVerificationWhenItIsSwitchedOff() throws Exception {
        probe.queue(FORWARD, Optional.of(FakeProbe.active(FORWARD, STOP, STOP)));
        target.with("public.orders", 9, "999");

        CutoverStatus status = coordinator(false, REVERSE).switchTo(Database.TARGET);

        assertThat(status.active()).isEqualTo(Database.TARGET);
    }

    @Test
    void abandonsAndReopensTheGateWhenSequenceSynchronisationFails() {
        probe.queue(FORWARD, Optional.of(FakeProbe.active(FORWARD, STOP, STOP)));
        failSequences = true;

        assertThatThrownBy(() -> coordinator(true, REVERSE).switchTo(Database.TARGET))
                .isInstanceOf(CutoverException.class)
                .hasMessageContaining("sequence sync broke");

        assertUnchanged();
    }

    @Test
    void doesNotSwitchWhenInFlightWritesDoNotFinish() throws Exception {
        WritePermit stuck = gate.enter(Duration.ofMillis(10));

        assertThatThrownBy(() -> coordinator(true, REVERSE).switchTo(Database.TARGET))
                .isInstanceOf(CutoverException.class)
                .hasMessageContaining("in flight");

        assertUnchanged();
        stuck.close();
    }

    @Test
    void refusesToSwitchBackWhenNoReverseSlotIsConfiguredAndNeverClosesTheGate() throws Exception {
        probe.queue(FORWARD, Optional.of(FakeProbe.active(FORWARD, STOP, STOP)));
        CutoverCoordinator forward = coordinator(true, "");
        forward.switchTo(Database.TARGET);

        assertThatThrownBy(() -> forward.switchTo(Database.SOURCE))
                .isInstanceOf(CutoverException.class)
                .hasMessageContaining("reverse replication");

        assertThat(gate.active()).isEqualTo(Database.TARGET);
        assertThat(gate.isOpen()).isTrue();
    }

    @Test
    void switchesBackUsingTheReverseSlot() throws Exception {
        probe.queue(FORWARD, Optional.of(FakeProbe.active(FORWARD, STOP, STOP)))
                .queue(REVERSE, Optional.of(FakeProbe.active(REVERSE, STOP, STOP)));
        CutoverCoordinator coordinator = coordinator(true, REVERSE);

        coordinator.switchTo(Database.TARGET);
        coordinator.switchTo(Database.SOURCE);

        assertThat(gate.active()).isEqualTo(Database.SOURCE);
        assertThat(sequenceCalls).containsExactly("SOURCE->TARGET", "TARGET->SOURCE");
    }

    @Test
    void refusesToSwitchToTheActiveDatabase() {
        assertThatThrownBy(() -> coordinator(true, REVERSE).switchTo(Database.SOURCE))
                .isInstanceOf(IllegalCutoverTransitionException.class);

        assertThat(gate.isOpen()).isTrue();
    }

    @Test
    void reportsTheOutcomeOfTheLastAttempt() {
        probe.queue(FORWARD, Optional.empty());
        CutoverCoordinator coordinator = coordinator(true, REVERSE);

        assertThatThrownBy(() -> coordinator.switchTo(Database.TARGET)).isInstanceOf(CutoverException.class);

        assertThat(coordinator.status().lastOutcome()).startsWith("aborted in CATCHING_UP");
    }

    private void assertUnchanged() {
        assertThat(gate.active()).isEqualTo(Database.SOURCE);
        assertThat(gate.isOpen()).isTrue();
        assertThat(machine.snapshot().phase()).isEqualTo(CutoverPhase.STEADY);
        assertThat(machine.snapshot().active()).isEqualTo(Database.SOURCE);
    }
}
