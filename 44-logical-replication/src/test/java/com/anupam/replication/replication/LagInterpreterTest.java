package com.anupam.replication.replication;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.replication.replication.LagAssessment.Severity;
import com.anupam.replication.replication.LagAssessment.State;
import org.junit.jupiter.api.Test;

class LagInterpreterTest {

    private static final long KB = 1024;
    private final LagInterpreter interpreter = new LagInterpreter(new LagThresholds(10 * KB, 100 * KB, 500 * KB));

    private static LagSample sample(boolean active, String walStatus, long retainedBytes, long unconfirmedBytes) {
        long current = 10_000_000L;
        return new LagSample("sub_migrate_slot", active, walStatus, new Lsn(current),
                new Lsn(current - retainedBytes), new Lsn(current - unconfirmedBytes), null);
    }

    @Test
    void missingSlotIsCritical() {
        LagAssessment assessment = interpreter.assess("sub_migrate_slot", null);

        assertThat(assessment.state()).isEqualTo(State.SLOT_MISSING);
        assertThat(assessment.severity()).isEqualTo(Severity.CRITICAL);
        assertThat(assessment.message()).contains("sub_migrate_slot");
    }

    @Test
    void lostSlotIsCriticalEvenIfItLooksActive() {
        LagAssessment assessment = interpreter.assess("s", sample(true, "lost", 0, 0));

        assertThat(assessment.state()).isEqualTo(State.SLOT_LOST);
        assertThat(assessment.severity()).isEqualTo(Severity.CRITICAL);
    }

    @Test
    void inactiveSlotWithLittleRetainedWalIsAWarning() {
        LagAssessment assessment = interpreter.assess("s", sample(false, "reserved", 1 * KB, 1 * KB));

        assertThat(assessment.state()).isEqualTo(State.SLOT_INACTIVE);
        assertThat(assessment.severity()).isEqualTo(Severity.WARNING);
    }

    @Test
    void inactiveSlotWithMuchRetainedWalIsCritical() {
        LagAssessment assessment = interpreter.assess("s", sample(false, "extended", 600 * KB, 600 * KB));

        assertThat(assessment.state()).isEqualTo(State.SLOT_INACTIVE);
        assertThat(assessment.severity()).isEqualTo(Severity.CRITICAL);
        assertThat(assessment.retainedBytes()).isEqualTo(600 * KB);
    }

    @Test
    void unreservedWalStatusIsCriticalBecauseTheSlotIsAboutToBeLost() {
        LagAssessment assessment = interpreter.assess("s", sample(true, "unreserved", 1 * KB, 1 * KB));

        assertThat(assessment.state()).isEqualTo(State.WAL_RETENTION_HIGH);
        assertThat(assessment.severity()).isEqualTo(Severity.CRITICAL);
    }

    @Test
    void retainedWalAboveTheCriticalLimitIsCritical() {
        LagAssessment assessment = interpreter.assess("s", sample(true, "extended", 500 * KB, 1 * KB));

        assertThat(assessment.state()).isEqualTo(State.WAL_RETENTION_HIGH);
        assertThat(assessment.severity()).isEqualTo(Severity.CRITICAL);
    }

    @Test
    void retainedWalAboveTheWarningLimitIsAWarning() {
        LagAssessment assessment = interpreter.assess("s", sample(true, "reserved", 100 * KB, 1 * KB));

        assertThat(assessment.state()).isEqualTo(State.WAL_RETENTION_HIGH);
        assertThat(assessment.severity()).isEqualTo(Severity.WARNING);
    }

    @Test
    void unconfirmedWalAboveTheLimitIsLagging() {
        LagAssessment assessment = interpreter.assess("s", sample(true, "reserved", 20 * KB, 10 * KB));

        assertThat(assessment.state()).isEqualTo(State.LAGGING);
        assertThat(assessment.severity()).isEqualTo(Severity.WARNING);
        assertThat(assessment.unconfirmedBytes()).isEqualTo(10 * KB);
    }

    @Test
    void activeSlotWithinLimitsIsHealthy() {
        LagAssessment assessment = interpreter.assess("s", sample(true, "reserved", 2 * KB, 1 * KB));

        assertThat(assessment.state()).isEqualTo(State.HEALTHY);
        assertThat(assessment.severity()).isEqualTo(Severity.OK);
    }

    @Test
    void walStatusIsNullForASlotThatNeverReservedWalAndIsStillJudgedByActivity() {
        LagSample neverReserved = new LagSample("s", true, null, new Lsn(1000), null, null, null);

        LagAssessment assessment = interpreter.assess("s", neverReserved);

        assertThat(assessment.state()).isEqualTo(State.HEALTHY);
        assertThat(assessment.retainedBytes()).isZero();
        assertThat(assessment.unconfirmedBytes()).isZero();
    }

    @Test
    void replayLagIsPassedThroughAndNullStaysNull() {
        LagSample withLag = new LagSample("s", true, "reserved", new Lsn(1000), new Lsn(900), new Lsn(950), 2.5);
        LagSample withoutLag = new LagSample("s", true, "reserved", new Lsn(1000), new Lsn(900), new Lsn(950), null);

        assertThat(interpreter.assess("s", withLag).replayLagSeconds()).isEqualTo(2.5);
        assertThat(interpreter.assess("s", withoutLag).replayLagSeconds()).isNull();
    }
}
