package com.anupam.clickhouse.query;

import java.util.regex.Pattern;

/**
 * Validates request parameters before they reach SQL. Identifiers (columns, bucket functions,
 * sort aliases) are only accepted through the whitelisting enums, and values are range-checked
 * here and still sent as bind parameters.
 */
public final class QueryValidator {

    /** Largest {@code days} for queries that do not depend on an {@link Interval}. */
    public static final int MAX_DAYS = 365;

    /** Largest {@code limit} for top-N queries. */
    public static final int MAX_LIMIT = 100;

    private static final Pattern EVENT_TYPE = Pattern.compile("[A-Za-z0-9_.-]{1,64}");

    private QueryValidator() {
    }

    /**
     * Checks a look-back in days.
     *
     * @throws InvalidQueryException if {@code days} is outside {@code 1..maxDays}
     */
    public static int days(int days, int maxDays) {
        if (days < 1 || days > maxDays) {
            throw new InvalidQueryException("days must be between 1 and " + maxDays);
        }
        return days;
    }

    /** Checks a look-back in days against {@link #MAX_DAYS}. */
    public static int days(int days) {
        return days(days, MAX_DAYS);
    }

    /**
     * Checks a top-N size.
     *
     * @throws InvalidQueryException if {@code limit} is outside {@code 1..MAX_LIMIT}
     */
    public static int limit(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidQueryException("limit must be between 1 and " + MAX_LIMIT);
        }
        return limit;
    }

    /**
     * Checks an optional event type filter.
     *
     * @return the value, or {@code null} if none was given
     * @throws InvalidQueryException if the value has characters outside letters, digits, dot, underscore, dash
     */
    public static String eventType(String eventType) {
        if (eventType == null || eventType.isBlank()) {
            return null;
        }
        if (!EVENT_TYPE.matcher(eventType).matches()) {
            throw new InvalidQueryException("eventType may only contain letters, digits, '.', '_' and '-' (max 64)");
        }
        return eventType;
    }
}
