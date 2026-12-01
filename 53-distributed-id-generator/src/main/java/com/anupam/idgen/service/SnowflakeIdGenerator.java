package com.anupam.idgen.service;

import java.time.Clock;

/**
 * Thread-safe Snowflake ID generator.
 * <p>
 * Layout of the positive 64-bit ID:
 * </p>
 * <pre>
 * | 1 bit sign (0) | 41 bits timestamp (ms since EPOCH) | 10 bits machine ID | 12 bits sequence |
 * </pre>
 * <p>
 * Clock regression: if the clock moves back by at most {@code maxBackwardMs}, the generator
 * waits until the clock catches up with the last issued timestamp. A larger regression
 * throws {@link IllegalStateException}. When all 4096 sequence values of a millisecond are
 * used, the generator waits for the next millisecond. State is kept in memory only, so a
 * restart after the host clock was set back is not detected.
 * </p>
 *
 * @author Anupam
 */
public class SnowflakeIdGenerator {

    /** Custom epoch: 2020-01-01T00:00:00Z in epoch milliseconds. */
    public static final long EPOCH = 1577836800000L;

    /** Number of bits used for the machine ID. */
    public static final long MACHINE_ID_BITS = 10L;
    /** Number of bits used for the sequence. */
    public static final long SEQUENCE_BITS = 12L;
    /** Number of bits used for the timestamp. */
    public static final long TIMESTAMP_BITS = 41L;

    /** Largest valid machine ID (1023). */
    public static final long MAX_MACHINE_ID = ~(-1L << MACHINE_ID_BITS);
    /** Largest sequence value within one millisecond (4095). */
    public static final long MAX_SEQUENCE = ~(-1L << SEQUENCE_BITS);
    /** Largest timestamp offset that fits in 41 bits. */
    public static final long MAX_TIMESTAMP = ~(-1L << TIMESTAMP_BITS);

    /** Left shift of the machine ID field. */
    public static final long MACHINE_ID_SHIFT = SEQUENCE_BITS;
    /** Left shift of the timestamp field. */
    public static final long TIMESTAMP_SHIFT = SEQUENCE_BITS + MACHINE_ID_BITS;

    private final long machineId;
    private final Clock clock;
    private final long maxBackwardMs;

    private long sequence = 0;
    private long lastTimestamp = -1;

    /**
     * Creates a generator using the system UTC clock and a 5 ms regression tolerance.
     *
     * @param machineId machine ID between 0 and {@link #MAX_MACHINE_ID}
     */
    public SnowflakeIdGenerator(long machineId) {
        this(machineId, Clock.systemUTC(), 5L);
    }

    /**
     * Creates a generator.
     *
     * @param machineId     machine ID between 0 and {@link #MAX_MACHINE_ID}
     * @param clock         time source
     * @param maxBackwardMs largest clock regression (ms) that is waited out instead of rejected
     * @throws IllegalArgumentException if the machine ID is out of range or maxBackwardMs is negative
     */
    public SnowflakeIdGenerator(long machineId, Clock clock, long maxBackwardMs) {
        if (machineId < 0 || machineId > MAX_MACHINE_ID) {
            throw new IllegalArgumentException("Machine ID must be between 0 and " + MAX_MACHINE_ID);
        }
        if (maxBackwardMs < 0) {
            throw new IllegalArgumentException("maxBackwardMs must not be negative");
        }
        this.machineId = machineId;
        this.clock = clock;
        this.maxBackwardMs = maxBackwardMs;
    }

    /**
     * Generates the next ID.
     *
     * @return a positive ID, greater than every ID previously returned by this instance
     * @throws IllegalStateException if the clock regressed by more than the tolerance,
     *                               is before the epoch, or the 41-bit timestamp is exhausted
     */
    public synchronized long nextId() {
        long timestamp = currentOffset();

        if (timestamp < lastTimestamp) {
            long backward = lastTimestamp - timestamp;
            if (backward > maxBackwardMs) {
                throw new IllegalStateException("Clock moved backwards by " + backward + " ms");
            }
            // Small regression: wait until the clock reaches the last issued timestamp.
            timestamp = waitUntilAfter(lastTimestamp - 1);
        }

        if (timestamp == lastTimestamp) {
            sequence = (sequence + 1) & MAX_SEQUENCE;
            if (sequence == 0) {
                // Sequence exhausted for this millisecond: wait for the next one.
                timestamp = waitUntilAfter(timestamp);
            }
        } else {
            sequence = 0;
        }

        lastTimestamp = timestamp;

        return (timestamp << TIMESTAMP_SHIFT)
                | (machineId << MACHINE_ID_SHIFT)
                | sequence;
    }

    /**
     * Returns the machine ID embedded in generated IDs.
     *
     * @return the machine ID
     */
    public long getMachineId() {
        return machineId;
    }

    private long currentOffset() {
        long offset = clock.millis() - EPOCH;
        if (offset < 0) {
            throw new IllegalStateException("Clock is before the Snowflake epoch");
        }
        if (offset > MAX_TIMESTAMP) {
            throw new IllegalStateException("41-bit timestamp space exhausted");
        }
        return offset;
    }

    private long waitUntilAfter(long threshold) {
        long timestamp = currentOffset();
        while (timestamp <= threshold) {
            Thread.onSpinWait();
            timestamp = currentOffset();
        }
        return timestamp;
    }
}
