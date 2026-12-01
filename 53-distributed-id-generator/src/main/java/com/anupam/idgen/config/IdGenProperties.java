package com.anupam.idgen.config;

import com.anupam.idgen.service.SnowflakeIdGenerator;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties bound from the {@code idgen.*} namespace.
 * <p>
 * Values are validated in the constructor, so an invalid or missing
 * {@code idgen.machine-id} makes the application fail at startup.
 * </p>
 *
 * @param machineId     Snowflake machine ID, between 0 and {@link SnowflakeIdGenerator#MAX_MACHINE_ID}; required
 * @param maxBackwardMs largest clock regression (ms) that is waited out; defaults to 5 when not set
 * @author Anupam
 */
@ConfigurationProperties(prefix = "idgen")
public record IdGenProperties(Long machineId, Long maxBackwardMs) {

    /** Default for {@code idgen.max-backward-ms}. */
    public static final long DEFAULT_MAX_BACKWARD_MS = 5L;

    /**
     * Validates and normalizes the bound values.
     *
     * @throws IllegalArgumentException if the machine ID is missing or out of range, or the backward limit is negative
     */
    public IdGenProperties {
        if (machineId == null) {
            throw new IllegalArgumentException("idgen.machine-id must be set");
        }
        if (machineId < 0 || machineId > SnowflakeIdGenerator.MAX_MACHINE_ID) {
            throw new IllegalArgumentException("idgen.machine-id must be between 0 and "
                    + SnowflakeIdGenerator.MAX_MACHINE_ID + " but was " + machineId);
        }
        if (maxBackwardMs == null) {
            maxBackwardMs = DEFAULT_MAX_BACKWARD_MS;
        }
        if (maxBackwardMs < 0) {
            throw new IllegalArgumentException("idgen.max-backward-ms must not be negative");
        }
    }
}
