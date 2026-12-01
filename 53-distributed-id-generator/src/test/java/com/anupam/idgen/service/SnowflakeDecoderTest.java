package com.anupam.idgen.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link SnowflakeDecoder}.
 *
 * @author Anupam
 */
class SnowflakeDecoderTest {

    /** Verifies the worked example from the blog post. */
    @Test
    void shouldDecodeWorkedExample() {
        SnowflakeDecoder.DecodedId d = SnowflakeDecoder.decode(4_194_304_000_028_677L);
        assertThat(d.timestamp()).isEqualTo(Instant.parse("2020-01-12T13:46:40Z"));
        assertThat(d.machineId()).isEqualTo(7);
        assertThat(d.sequence()).isEqualTo(5);
    }

    /** Verifies generate-then-decode returns the generator's time, machine ID and sequence. */
    @Test
    void shouldRoundTripGeneratedIds() {
        long[] timestamps = {SnowflakeIdGenerator.EPOCH, SnowflakeIdGenerator.EPOCH + 123_456_789L,
                SnowflakeIdGenerator.EPOCH + SnowflakeIdGenerator.MAX_TIMESTAMP};
        for (long ts : timestamps) {
            for (long machine : new long[] {0, 1, 511, 1023}) {
                SnowflakeIdGenerator gen = new SnowflakeIdGenerator(machine, new TestClock(ts), 5);
                for (int seq = 0; seq < 3; seq++) {
                    SnowflakeDecoder.DecodedId d = SnowflakeDecoder.decode(gen.nextId());
                    assertThat(d.timestamp().toEpochMilli()).isEqualTo(ts);
                    assertThat(d.machineId()).isEqualTo(machine);
                    assertThat(d.sequence()).isEqualTo(seq);
                }
            }
        }
    }

    /** Verifies negative IDs are rejected. */
    @Test
    void shouldRejectNegativeId() {
        assertThatThrownBy(() -> SnowflakeDecoder.decode(-1)).isInstanceOf(IllegalArgumentException.class);
    }
}
