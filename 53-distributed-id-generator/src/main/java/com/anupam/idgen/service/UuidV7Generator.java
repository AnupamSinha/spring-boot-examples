package com.anupam.idgen.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * Thread-safe, monotonic UUID v7 generator following RFC 9562.
 * <p>
 * Layout: 48-bit Unix millisecond timestamp, 4-bit version ({@code 0111}), 12-bit {@code rand_a}
 * used as a counter (RFC 9562 section 6.2, method 1), 2-bit variant ({@code 10}) and 62 random bits.
 * IDs from one generator never decrease: within a millisecond, or after the clock moves back,
 * the counter advances, and on counter overflow the timestamp field is advanced by 1 ms.
 * </p>
 *
 * @author Anupam
 */
public class UuidV7Generator {

    private static final long COUNTER_MAX = 0x0FFFL;               // 12 bits
    private static final long VARIANT_BITS = 0x8000000000000000L;  // top two bits = 10
    private static final long RAND_B_MASK = 0x3FFFFFFFFFFFFFFFL;   // low 62 bits

    private final Clock clock;
    private final RandomGenerator random;
    private long lastMillis = -1L;
    private long counter = 0L;

    /** Creates a generator using the system UTC clock and {@link SecureRandom}. */
    public UuidV7Generator() {
        this(Clock.systemUTC(), new SecureRandom());
    }

    /**
     * Creates a generator using {@link SecureRandom}.
     *
     * @param clock time source
     */
    public UuidV7Generator(Clock clock) {
        this(clock, new SecureRandom());
    }

    /**
     * Creates a generator.
     *
     * @param clock  time source
     * @param random source of random bits
     */
    public UuidV7Generator(Clock clock, RandomGenerator random) {
        this.clock = clock;
        this.random = random;
    }

    /**
     * Generates the next UUID v7.
     *
     * @return a UUID with version 7 and the RFC 9562 variant, greater than every previous result of this generator
     */
    public synchronized UUID next() {
        long now = clock.millis();

        if (now > lastMillis) {
            lastMillis = now;
            // Start in the lower half of the counter range to leave headroom within the millisecond.
            counter = random.nextInt(0x0800);
        } else {
            // Same millisecond, or the clock moved back: keep lastMillis and keep counting.
            counter++;
            if (counter > COUNTER_MAX) {
                lastMillis++; // borrow the next millisecond
                counter = 0;
            }
        }

        long msb = (lastMillis << 16)   // 48-bit timestamp in the top 48 bits
                | (0x7L << 12)          // version 7 (long literal, no int shift surprise)
                | counter;              // 12-bit rand_a used as counter
        long lsb = (random.nextLong() & RAND_B_MASK) | VARIANT_BITS;
        return new UUID(msb, lsb);
    }
}
