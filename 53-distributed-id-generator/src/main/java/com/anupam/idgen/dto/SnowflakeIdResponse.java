package com.anupam.idgen.dto;

/**
 * Response holding a Snowflake ID.
 * <p>
 * The ID is a decimal string, not a JSON number: JavaScript parses JSON numbers as doubles,
 * which hold integers exactly only up to 2^53 - 1, and Snowflake IDs use up to 63 bits.
 * </p>
 *
 * @param id the ID as a decimal string
 * @author Anupam
 */
public record SnowflakeIdResponse(String id) {
}
