package com.anupam.idgen.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link UuidV7Generator}: RFC 9562 version and variant bits, timestamp placement,
 * and monotonic ordering.
 *
 * @author Anupam
 */
class UuidV7GeneratorTest {

    private static final long NOW = 1_700_000_000_123L;

    /** Verifies version 7, the RFC 9562 variant and the text form markers. */
    @Test
    void shouldSetVersionAndVariant() {
        UuidV7Generator gen = new UuidV7Generator();
        for (int i = 0; i < 1000; i++) {
            UUID u = gen.next();
            assertThat(u.version()).isEqualTo(7);
            assertThat(u.variant()).isEqualTo(2);
            String text = u.toString();
            assertThat(text.charAt(14)).isEqualTo('7');
            assertThat(text.charAt(19)).isIn('8', '9', 'a', 'b');
        }
    }

    /** Verifies the Unix millisecond timestamp occupies the top 48 bits. */
    @Test
    void shouldEncodeTimestampInTop48Bits() {
        UUID u = new UuidV7Generator(new TestClock(NOW)).next();
        assertThat(u.getMostSignificantBits() >>> 16).isEqualTo(NOW);
    }

    /** Verifies version and variant survive all-ones and all-zeros random input (the bug the post describes). */
    @Test
    void shouldKeepFixedBitsForExtremeRandomValues() {
        for (long value : new long[] {-1L, 0L}) {
            UuidV7Generator gen = new UuidV7Generator(new TestClock(NOW), constant(value));
            for (int i = 0; i < 3; i++) {
                UUID u = gen.next();
                assertThat(u.version()).isEqualTo(7);
                assertThat(u.variant()).isEqualTo(2);
                assertThat(u.getMostSignificantBits() >>> 16).isEqualTo(NOW);
            }
            // With all-ones input, all 62 rand_b bits must be ones: the mask keeps 62 bits, not 60.
            if (value == -1L) {
                assertThat(gen.next().getLeastSignificantBits()).isEqualTo(0xBFFFFFFFFFFFFFFFL);
            }
        }
    }

    /** Verifies strict ordering and uniqueness within one millisecond, including counter overflow. */
    @Test
    void shouldBeMonotonicWithinSameMillisecond() {
        UuidV7Generator gen = new UuidV7Generator(new TestClock(NOW));
        UUID prev = gen.next();
        Set<UUID> seen = new HashSet<>();
        seen.add(prev);
        for (int i = 0; i < 10_000; i++) { // more than 4096 per ms forces borrowing the next millisecond
            UUID next = gen.next();
            assertThat(compareUnsigned(next, prev)).isPositive();
            assertThat(seen.add(next)).isTrue();
            assertThat(next.version()).isEqualTo(7);
            prev = next;
        }
    }

    /** Verifies IDs never decrease when the clock moves backwards. */
    @Test
    void shouldStayMonotonicWhenClockMovesBack() {
        TestClock clock = new TestClock(NOW);
        UuidV7Generator gen = new UuidV7Generator(clock);
        UUID first = gen.next();
        clock.set(NOW - 1000);
        UUID second = gen.next();
        assertThat(compareUnsigned(second, first)).isPositive();
        assertThat(second.getMostSignificantBits() >>> 16).isEqualTo(NOW);
    }

    /** Verifies IDs from later milliseconds sort after earlier ones, both as bits and as text. */
    @Test
    void shouldOrderByTime() {
        TestClock clock = new TestClock(NOW);
        UuidV7Generator gen = new UuidV7Generator(clock);
        UUID a = gen.next();
        clock.advance(1);
        UUID b = gen.next();
        assertThat(compareUnsigned(b, a)).isPositive();
        assertThat(b.toString()).isGreaterThan(a.toString());
    }

    /** Verifies uniqueness when many threads share one generator with the real clock. */
    @Test
    void shouldBeUniqueUnderConcurrency() throws Exception {
        UuidV7Generator gen = new UuidV7Generator();
        int threads = 16;
        int perThread = 5_000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<List<UUID>>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    List<UUID> ids = new ArrayList<>(perThread);
                    for (int i = 0; i < perThread; i++) {
                        ids.add(gen.next());
                    }
                    return ids;
                }));
            }
            Set<UUID> all = new HashSet<>();
            for (Future<List<UUID>> f : futures) {
                List<UUID> ids = f.get();
                for (int i = 1; i < ids.size(); i++) {
                    assertThat(compareUnsigned(ids.get(i), ids.get(i - 1))).isPositive();
                }
                all.addAll(ids);
            }
            assertThat(all).hasSize(threads * perThread);
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * Compares UUIDs as unsigned 128-bit values, which matches byte order in PostgreSQL's
     * {@code uuid} type. {@link UUID#compareTo} compares signed longs and is not used here.
     */
    private static int compareUnsigned(UUID a, UUID b) {
        int c = Long.compareUnsigned(a.getMostSignificantBits(), b.getMostSignificantBits());
        return c != 0 ? c : Long.compareUnsigned(a.getLeastSignificantBits(), b.getLeastSignificantBits());
    }

    private static RandomGenerator constant(long value) {
        return new RandomGenerator() {
            @Override
            public long nextLong() {
                return value;
            }

            @Override
            public int nextInt(int bound) {
                return value == 0 ? 0 : bound - 1;
            }
        };
    }
}
