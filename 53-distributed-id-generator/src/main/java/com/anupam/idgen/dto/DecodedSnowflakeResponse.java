package com.anupam.idgen.dto;

import java.time.Instant;

/**
 * Response describing the fields of a Snowflake ID.
 *
 * @param id        the ID as a decimal string (see {@link SnowflakeIdResponse} for why)
 * @param timestamp creation time
 * @param machineId machine ID that generated the ID
 * @param sequence  sequence number within the millisecond
 * @author Anupam
 */
public record DecodedSnowflakeResponse(String id, Instant timestamp, long machineId, long sequence) {
}
