package com.anupam.idgen.service;

import java.time.Instant;

/**
 * Decodes Snowflake IDs produced by {@link SnowflakeIdGenerator} into their fields.
 *
 * @author Anupam
 */
public final class SnowflakeDecoder {

    private SnowflakeDecoder() {
    }

    /**
     * The fields of a Snowflake ID.
     *
     * @param timestamp creation time (millisecond precision)
     * @param machineId machine ID that generated the ID
     * @param sequence  sequence number within the millisecond
     */
    public record DecodedId(Instant timestamp, long machineId, long sequence) {
    }

    /**
     * Decodes an ID.
     *
     * @param id a non-negative Snowflake ID
     * @return the decoded fields
     * @throws IllegalArgumentException if the ID is negative
     */
    public static DecodedId decode(long id) {
        if (id < 0) {
            throw new IllegalArgumentException("Snowflake IDs are non-negative");
        }
        long timestampMs = (id >> SnowflakeIdGenerator.TIMESTAMP_SHIFT) + SnowflakeIdGenerator.EPOCH;
        long machineId = (id >> SnowflakeIdGenerator.MACHINE_ID_SHIFT) & SnowflakeIdGenerator.MAX_MACHINE_ID;
        long sequence = id & SnowflakeIdGenerator.MAX_SEQUENCE;
        return new DecodedId(Instant.ofEpochMilli(timestampMs), machineId, sequence);
    }
}
