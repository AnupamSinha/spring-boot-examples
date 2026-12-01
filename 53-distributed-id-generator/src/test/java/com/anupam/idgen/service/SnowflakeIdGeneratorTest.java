package com.anupam.idgen.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link SnowflakeIdGenerator}: layout, ordering, concurrency,
 * sequence rollover and clock regression.
 *
 * @author Anupam
 */
class SnowflakeIdGeneratorTest {

    private static final long START = SnowflakeIdGenerator.EPOCH + 1_000_000_000L;

    /** Verifies the bit layout against the worked example from the blog post. */
    @Test
    void shouldMatchWorkedExample() {
        SnowflakeIdGenerator gen = new SnowflakeIdGenerator(7, new TestClock(START), 5);
        long id = 0;
        for (int i = 0; i < 6; i++) { // the 6th ID in the millisecond has sequence 5
            id = gen.nextId();
        }
        assertThat(id).isEqualTo(4_194_304_000_028_677L);
    }

    /** Verifies IDs are strictly increasing in a single thread with the real clock. */
    @Test
    void shouldGenerateStrictlyIncreasingIds() {
        SnowflakeIdGenerator gen = new SnowflakeIdGenerator(1);
        long prev = gen.nextId();
        for (int i = 0; i < 50_000; i++) {
            long next = gen.nextId();
            assertThat(next).isGreaterThan(prev);
            prev = next;
        }
    }

    /** Verifies IDs are unique, and increasing per thread, when many threads share one generator. */
    @Test
    void shouldGenerateUniqueIdsUnderConcurrency() throws Exception {
        SnowflakeIdGenerator gen = new SnowflakeIdGenerator(3);
        int threads = 32;
        int perThread = 10_000;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<long[]>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                Callable<long[]> task = () -> {
                    start.await();
                    long[] ids = new long[perThread];
                    for (int i = 0; i < perThread; i++) {
                        ids[i] = gen.nextId();
                    }
                    return ids;
                };
                futures.add(pool.submit(task));
            }
            start.countDown();
            Set<Long> all = new HashSet<>();
            for (Future<long[]> f : futures) {
                long[] ids = f.get();
                for (int i = 0; i < ids.length; i++) {
                    if (i > 0) {
                        assertThat(ids[i]).isGreaterThan(ids[i - 1]);
                    }
                    assertThat(all.add(ids[i])).as("duplicate id %d", ids[i]).isTrue();
                }
            }
            assertThat(all).hasSize(threads * perThread);
        } finally {
            pool.shutdownNow();
        }
    }

    /** Verifies that after 4096 IDs in one millisecond the generator waits for the next millisecond. */
    @Test
    void shouldRollOverSequenceByWaitingForNextMillisecond() {
        TestClock clock = new TestClock(START);
        SnowflakeIdGenerator gen = new SnowflakeIdGenerator(1, clock, 5);

        long last = 0;
        for (int i = 0; i < 4096; i++) {
            last = gen.nextId();
        }
        assertThat(SnowflakeDecoder.decode(last).sequence()).isEqualTo(4095);
        assertThat(SnowflakeDecoder.decode(last).timestamp().toEpochMilli()).isEqualTo(START);

        // The next call exhausts the sequence. The clock only advances after a few more reads,
        // so the generator must spin rather than reuse the millisecond.
        int readsBefore = clock.reads();
        clock.onRead(n -> {
            if (n >= readsBefore + 4) {
                clock.set(START + 1);
            }
        });
        long next = gen.nextId();

        SnowflakeDecoder.DecodedId decoded = SnowflakeDecoder.decode(next);
        assertThat(decoded.sequence()).isZero();
        assertThat(decoded.timestamp().toEpochMilli()).isEqualTo(START + 1);
        assertThat(next).isGreaterThan(last);
        assertThat(clock.reads()).isGreaterThanOrEqualTo(readsBefore + 4);
    }

    /** Verifies a small clock regression is waited out and never yields a duplicate or smaller ID. */
    @Test
    void shouldWaitOutSmallClockRegression() {
        TestClock clock = new TestClock(START);
        SnowflakeIdGenerator gen = new SnowflakeIdGenerator(1, clock, 5);
        long first = gen.nextId();

        clock.set(START - 3);
        int readsBefore = clock.reads();
        clock.onRead(n -> {
            if (n >= readsBefore + 5) {
                clock.set(START);
            }
        });
        long second = gen.nextId();

        assertThat(second).isGreaterThan(first);
        SnowflakeDecoder.DecodedId decoded = SnowflakeDecoder.decode(second);
        assertThat(decoded.timestamp().toEpochMilli()).isEqualTo(START);
        assertThat(decoded.sequence()).isEqualTo(1);
        assertThat(clock.reads()).isGreaterThanOrEqualTo(readsBefore + 5);
    }

    /** Verifies a regression of exactly the tolerance is waited out. */
    @Test
    void shouldAcceptRegressionAtTolerance() {
        TestClock clock = new TestClock(START);
        SnowflakeIdGenerator gen = new SnowflakeIdGenerator(1, clock, 5);
        long first = gen.nextId();

        clock.set(START - 5);
        int readsBefore = clock.reads();
        clock.onRead(n -> {
            if (n >= readsBefore + 2) {
                clock.set(START + 2);
            }
        });
        assertThat(gen.nextId()).isGreaterThan(first);
    }

    /** Verifies a regression beyond the tolerance throws and leaves the generator usable. */
    @Test
    void shouldRejectRegressionBeyondTolerance() {
        TestClock clock = new TestClock(START);
        SnowflakeIdGenerator gen = new SnowflakeIdGenerator(1, clock, 5);
        long first = gen.nextId();

        clock.set(START - 6);
        assertThatThrownBy(gen::nextId)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("6 ms");

        clock.set(START + 1);
        long next = gen.nextId();
        assertThat(next).isGreaterThan(first);
        assertThat(SnowflakeDecoder.decode(next).timestamp().toEpochMilli()).isEqualTo(START + 1);
    }

    /** Verifies a zero tolerance rejects any regression. */
    @Test
    void shouldRejectAnyRegressionWithZeroTolerance() {
        TestClock clock = new TestClock(START);
        SnowflakeIdGenerator gen = new SnowflakeIdGenerator(1, clock, 0);
        gen.nextId();
        clock.set(START - 1);
        assertThatThrownBy(gen::nextId).isInstanceOf(IllegalStateException.class);
    }

    /** Verifies machine ID bounds are enforced and the value is embedded in every ID. */
    @Test
    void shouldValidateMachineId() {
        assertThatThrownBy(() -> new SnowflakeIdGenerator(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SnowflakeIdGenerator(1024)).isInstanceOf(IllegalArgumentException.class);
        assertThat(SnowflakeDecoder.decode(new SnowflakeIdGenerator(1023).nextId()).machineId()).isEqualTo(1023);
        assertThat(SnowflakeDecoder.decode(new SnowflakeIdGenerator(0).nextId()).machineId()).isZero();
    }

    /** Verifies a clock before the epoch is rejected instead of producing a negative ID. */
    @Test
    void shouldRejectClockBeforeEpoch() {
        SnowflakeIdGenerator gen = new SnowflakeIdGenerator(1, new TestClock(SnowflakeIdGenerator.EPOCH - 1), 5);
        assertThatThrownBy(gen::nextId).isInstanceOf(IllegalStateException.class);
    }

    /** Verifies a timestamp beyond 41 bits is rejected instead of overflowing into the sign bit. */
    @Test
    void shouldRejectExhaustedTimestampSpace() {
        long beyond = SnowflakeIdGenerator.EPOCH + SnowflakeIdGenerator.MAX_TIMESTAMP + 1;
        SnowflakeIdGenerator gen = new SnowflakeIdGenerator(1, new TestClock(beyond), 5);
        assertThatThrownBy(gen::nextId).isInstanceOf(IllegalStateException.class);
    }

    /** Verifies the largest valid timestamp still produces a positive ID above 2^53 (why the API returns strings). */
    @Test
    void shouldProducePositiveIdsBeyondJavaScriptSafeInteger() {
        long last = SnowflakeIdGenerator.EPOCH + SnowflakeIdGenerator.MAX_TIMESTAMP;
        long id = new SnowflakeIdGenerator(1023, new TestClock(last), 5).nextId();
        assertThat(id).isPositive().isGreaterThan((1L << 53) - 1);
    }
}
