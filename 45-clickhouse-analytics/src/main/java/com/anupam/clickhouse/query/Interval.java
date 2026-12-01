package com.anupam.clickhouse.query;

import java.util.Locale;

/**
 * Time bucket sizes for the time-series query. Each constant carries a fixed SQL expression and
 * the longest look-back that keeps the result at a sensible number of rows.
 */
public enum Interval {

    /** One bucket per minute, at most 2 days of history. */
    MINUTE("toStartOfMinute(event_time)", 2),
    /** One bucket per hour, at most 31 days of history. */
    HOUR("toStartOfHour(event_time)", 31),
    /** One bucket per day, at most 365 days of history. */
    DAY("toStartOfDay(event_time)", 365);

    private final String bucketExpression;
    private final int maxDays;

    Interval(String bucketExpression, int maxDays) {
        this.bucketExpression = bucketExpression;
        this.maxDays = maxDays;
    }

    /** SQL expression that truncates {@code event_time} to the bucket start. */
    public String bucketExpression() {
        return bucketExpression;
    }

    /** Largest {@code days} value allowed for this interval. */
    public int maxDays() {
        return maxDays;
    }

    /**
     * Looks up an interval by name, ignoring case.
     *
     * @throws InvalidQueryException if the name is not whitelisted
     */
    public static Interval parse(String value) {
        if (value != null) {
            for (Interval i : values()) {
                if (i.name().equals(value.strip().toUpperCase(Locale.ROOT))) {
                    return i;
                }
            }
        }
        throw new InvalidQueryException("interval must be one of minute, hour, day");
    }
}
