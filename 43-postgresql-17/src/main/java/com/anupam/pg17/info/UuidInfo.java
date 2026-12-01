package com.anupam.pg17.info;

import java.time.Instant;

/**
 * Result of {@code uuid_extract_version} and {@code uuid_extract_timestamp}.
 *
 * @param uuid      the input
 * @param version   UUID version, or null if the variant is not RFC 4122
 * @param timestamp embedded timestamp, null unless PostgreSQL can extract one for this version
 */
public record UuidInfo(String uuid, Integer version, Instant timestamp) {
}
