package com.anupam.clickhouse.query;

import java.util.Locale;

/**
 * Columns a caller may group by. Only the constants of this enum can reach the SQL text, because
 * a column name cannot be sent as a bind parameter.
 */
public enum Dimension {

    /** The {@code country} column. */
    COUNTRY("country"),
    /** The {@code device} column. */
    DEVICE("device"),
    /** The {@code event_type} column. */
    EVENT_TYPE("event_type");

    private final String column;

    Dimension(String column) {
        this.column = column;
    }

    /** The SQL column name. Always one of the fixed literals above. */
    public String column() {
        return column;
    }

    /**
     * Looks up a dimension by name, ignoring case.
     *
     * @throws InvalidQueryException if the name is not whitelisted
     */
    public static Dimension parse(String value) {
        if (value != null) {
            for (Dimension d : values()) {
                if (d.name().equals(value.strip().toUpperCase(Locale.ROOT))) {
                    return d;
                }
            }
        }
        throw new InvalidQueryException("dimension must be one of country, device, event_type");
    }
}
