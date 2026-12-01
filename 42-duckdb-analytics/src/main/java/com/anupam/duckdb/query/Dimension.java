package com.anupam.duckdb.query;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Columns a client may group, partition or pivot by. Request values are mapped to these
 * constants; the column name that ends up in SQL always comes from here, never from the request.
 */
public enum Dimension {

    /** Order country (VARCHAR). */
    COUNTRY("country"),

    /** Product category (VARCHAR). */
    CATEGORY("category"),

    /** Customer identifier (BIGINT). */
    CUSTOMER("customer_id");

    private final String column;

    Dimension(String column) {
        this.column = column;
    }

    /**
     * The SQL column name.
     *
     * @return a trusted identifier
     */
    public String column() {
        return column;
    }

    /**
     * Parses a request value against the whitelist.
     *
     * @param value request value, case-insensitive
     * @param name  parameter name used in the error message
     * @return the matching constant
     * @throws InvalidRequestException if the value is missing or not allowed
     */
    public static Dimension parse(String value, String name) {
        if (value != null) {
            for (Dimension d : values()) {
                if (d.name().equalsIgnoreCase(value.trim())) {
                    return d;
                }
            }
        }
        String allowed = Arrays.stream(values())
                .map(d -> d.name().toLowerCase(Locale.ROOT))
                .collect(Collectors.joining(", "));
        throw new InvalidRequestException("Invalid " + name + ". Allowed: " + allowed);
    }
}
