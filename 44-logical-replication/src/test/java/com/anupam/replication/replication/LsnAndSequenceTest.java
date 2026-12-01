package com.anupam.replication.replication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class LsnAndSequenceTest {

    @Test
    void parsesAndPrintsTheTextForm() {
        Lsn lsn = Lsn.parse("16/B374D848");

        assertThat(lsn.value()).isEqualTo((0x16L << 32) | 0xB374D848L);
        assertThat(lsn).hasToString("16/B374D848");
        assertThat(Lsn.parse("0/16B3748")).hasToString("0/16B3748");
    }

    @Test
    void comparesAcrossTheHighWord() {
        assertThat(Lsn.parse("1/0")).isGreaterThan(Lsn.parse("0/FFFFFFFF"));
        assertThat(Lsn.parse("0/10")).isEqualByComparingTo(Lsn.parse("0/10"));
    }

    @Test
    void comparesAsUnsigned() {
        assertThat(Lsn.parse("FFFFFFFF/0")).isGreaterThan(Lsn.parse("7FFFFFFF/0"));
    }

    @Test
    void rejectsInvalidText() {
        for (String bad : new String[] {"", "0", "/10", "10/", "xyz/10", "0/zz", "100000000/0"}) {
            assertThatThrownBy(() -> Lsn.parse(bad)).as(bad).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> Lsn.parse(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void bytesBetweenNeverGoesNegative() {
        assertThat(Lsn.bytesBetween(Lsn.parse("0/200"), Lsn.parse("0/100"))).isEqualTo(0x100);
        assertThat(Lsn.bytesBetween(Lsn.parse("0/100"), Lsn.parse("0/200"))).isZero();
    }

    @Test
    void hasConfirmedNeedsAnActiveSlotAtOrBeyondThePosition() {
        Lsn current = Lsn.parse("0/500");
        LagSample at = new LagSample("s", true, "reserved", current, Lsn.parse("0/1"), Lsn.parse("0/400"), null);
        LagSample inactive = new LagSample("s", false, "reserved", current, Lsn.parse("0/1"), Lsn.parse("0/500"), null);
        LagSample neverConfirmed = new LagSample("s", true, "reserved", current, Lsn.parse("0/1"), null, null);

        assertThat(at.hasConfirmed(Lsn.parse("0/400"))).isTrue();
        assertThat(at.hasConfirmed(Lsn.parse("0/401"))).isFalse();
        assertThat(inactive.hasConfirmed(Lsn.parse("0/500"))).isFalse();
        assertThat(neverConfirmed.hasConfirmed(Lsn.parse("0/1"))).isFalse();
    }

    @Test
    void sequenceTargetIsLastValuePlusMargin() {
        assertThat(SequenceSynchronizer.targetValue(3000, Long.MAX_VALUE, 1000)).isEqualTo(4000);
        assertThat(SequenceSynchronizer.targetValue(0, Long.MAX_VALUE, 0)).isZero();
    }

    @Test
    void sequenceTargetNeverExceedsTheSequenceMaximum() {
        assertThat(SequenceSynchronizer.targetValue(2_147_483_000L, 2_147_483_647L, 1000)).isEqualTo(2_147_483_647L);
        assertThat(SequenceSynchronizer.targetValue(Long.MAX_VALUE - 5, Long.MAX_VALUE, 1000)).isEqualTo(Long.MAX_VALUE);
        assertThat(SequenceSynchronizer.targetValue(1, 100, 1000)).isEqualTo(100);
    }
}
