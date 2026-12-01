package com.anupam.replication.cutover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.replication.routing.Database;
import org.junit.jupiter.api.Test;

class CutoverStateMachineTest {

    @Test
    void walksThroughEveryPhaseAndChangesTheActiveDatabaseOnlyAtTheEnd() {
        CutoverStateMachine machine = new CutoverStateMachine(Database.SOURCE);

        machine.begin(Database.TARGET);
        assertThat(machine.snapshot().phase()).isEqualTo(CutoverPhase.DRAINING);
        assertThat(machine.snapshot().active()).isEqualTo(Database.SOURCE);
        assertThat(machine.snapshot().pendingTarget()).isEqualTo(Database.TARGET);

        machine.drained();
        assertThat(machine.snapshot().phase()).isEqualTo(CutoverPhase.CATCHING_UP);
        machine.caughtUp();
        assertThat(machine.snapshot().phase()).isEqualTo(CutoverPhase.VERIFYING);
        machine.verified();
        assertThat(machine.snapshot().phase()).isEqualTo(CutoverPhase.SWITCHING);
        assertThat(machine.snapshot().active()).isEqualTo(Database.SOURCE);

        machine.complete();
        CutoverSnapshot done = machine.snapshot();
        assertThat(done.phase()).isEqualTo(CutoverPhase.STEADY);
        assertThat(done.active()).isEqualTo(Database.TARGET);
        assertThat(done.pendingTarget()).isNull();
        assertThat(done.lastOutcome()).contains("TARGET");
    }

    @Test
    void refusesToSwitchToTheDatabaseThatIsAlreadyActive() {
        CutoverStateMachine machine = new CutoverStateMachine(Database.TARGET);

        assertThatThrownBy(() -> machine.begin(Database.TARGET))
                .isInstanceOf(IllegalCutoverTransitionException.class)
                .hasMessageContaining("already the active");
    }

    @Test
    void refusesASecondSwitchWhileOneIsRunning() {
        CutoverStateMachine machine = new CutoverStateMachine(Database.SOURCE);
        machine.begin(Database.TARGET);

        assertThatThrownBy(() -> machine.begin(Database.TARGET))
                .isInstanceOf(IllegalCutoverTransitionException.class)
                .hasMessageContaining("in progress");
    }

    @Test
    void refusesStepsOutOfOrder() {
        CutoverStateMachine machine = new CutoverStateMachine(Database.SOURCE);

        assertThatThrownBy(machine::drained).isInstanceOf(IllegalCutoverTransitionException.class);
        assertThatThrownBy(machine::complete).isInstanceOf(IllegalCutoverTransitionException.class);

        machine.begin(Database.TARGET);
        assertThatThrownBy(machine::caughtUp).isInstanceOf(IllegalCutoverTransitionException.class);
        assertThatThrownBy(machine::verified).isInstanceOf(IllegalCutoverTransitionException.class);
        assertThatThrownBy(machine::complete).isInstanceOf(IllegalCutoverTransitionException.class);
    }

    @Test
    void abortFromEveryPhaseLeavesTheActiveDatabaseUnchanged() {
        for (int steps = 0; steps <= 3; steps++) {
            CutoverStateMachine machine = new CutoverStateMachine(Database.SOURCE);
            machine.begin(Database.TARGET);
            if (steps >= 1) {
                machine.drained();
            }
            if (steps >= 2) {
                machine.caughtUp();
            }
            if (steps >= 3) {
                machine.verified();
            }

            machine.abort("test");

            CutoverSnapshot snapshot = machine.snapshot();
            assertThat(snapshot.phase()).isEqualTo(CutoverPhase.STEADY);
            assertThat(snapshot.active()).isEqualTo(Database.SOURCE);
            assertThat(snapshot.pendingTarget()).isNull();
            assertThat(snapshot.lastOutcome()).startsWith("aborted in").endsWith("test");
        }
    }

    @Test
    void abortWithoutASwitchIsRejected() {
        CutoverStateMachine machine = new CutoverStateMachine(Database.SOURCE);

        assertThatThrownBy(() -> machine.abort("x")).isInstanceOf(IllegalCutoverTransitionException.class);
    }

    @Test
    void canSwitchBackAfterASwitch() {
        CutoverStateMachine machine = new CutoverStateMachine(Database.SOURCE);
        run(machine, Database.TARGET);
        run(machine, Database.SOURCE);

        assertThat(machine.snapshot().active()).isEqualTo(Database.SOURCE);
    }

    private static void run(CutoverStateMachine machine, Database target) {
        machine.begin(target);
        machine.drained();
        machine.caughtUp();
        machine.verified();
        machine.complete();
    }
}
