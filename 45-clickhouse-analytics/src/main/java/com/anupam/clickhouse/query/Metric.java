package com.anupam.clickhouse.query;

import java.util.Locale;

/** Measures a top-N query can be ranked by. Maps to fixed result aliases, never to caller text. */
public enum Metric {

    /** Number of events. */
    EVENTS("event_count"),
    /** Sum of {@code amount}. */
    REVENUE("total_revenue"),
    /** Approximate number of distinct users ({@code uniq}). */
    UNIQUE_USERS("unique_users");

    private final String alias;

    Metric(String alias) {
        this.alias = alias;
    }

    /** The result column alias used in {@code ORDER BY}. Always one of the fixed literals above. */
    public String alias() {
        return alias;
    }

    /**
     * Looks up a metric by name, ignoring case.
     *
     * @throws InvalidQueryException if the name is not whitelisted
     */
    public static Metric parse(String value) {
        if (value != null) {
            for (Metric m : values()) {
                if (m.name().equals(value.strip().toUpperCase(Locale.ROOT))) {
                    return m;
                }
            }
        }
        throw new InvalidQueryException("metric must be one of events, revenue, unique_users");
    }
}
