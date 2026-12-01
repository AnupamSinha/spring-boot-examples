package com.anupam.jpavsjooq.domain;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Time helper. Every persistence tool returns {@link OffsetDateTime} with whatever offset it
 * prefers, so values are normalised to UTC at the boundary. That makes records comparable with
 * {@code equals} across implementations.
 *
 * @author Anupam
 */
public final class Times {

    private Times() {
    }

    /**
     * Converts a timestamp to the same instant at UTC.
     *
     * @param value the timestamp, may be {@code null}
     * @return the same instant with a UTC offset, or {@code null}
     */
    public static OffsetDateTime utc(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(ZoneOffset.UTC);
    }

    /**
     * Converts the many timestamp representations a native query can return into a UTC
     * {@link OffsetDateTime}.
     *
     * @param value an {@link OffsetDateTime}, {@link java.time.Instant}, {@link java.sql.Timestamp}
     *              or {@link java.time.ZonedDateTime}
     * @return the value at UTC
     * @throws IllegalArgumentException for any other type
     */
    public static OffsetDateTime fromDriver(Object value) {
        return switch (value) {
            case OffsetDateTime odt -> utc(odt);
            case java.time.ZonedDateTime zdt -> utc(zdt.toOffsetDateTime());
            case java.time.Instant instant -> instant.atOffset(ZoneOffset.UTC);
            case java.sql.Timestamp ts -> ts.toInstant().atOffset(ZoneOffset.UTC);
            default -> throw new IllegalArgumentException("Unsupported timestamp type: " + value.getClass());
        };
    }
}
