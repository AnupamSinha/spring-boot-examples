package com.anupam.duckdb.query;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** Result columns of the revenue query that a client may sort by. */
public enum SortField {

    /** Sort by the group key. */
    KEY("group_key"),

    /** Sort by the number of orders. */
    ORDERS("orders"),

    /** Sort by total revenue. */
    REVENUE("revenue_cents"),

    /** Sort by average order value. */
    AVERAGE("avg_order_cents");

    private final String column;

    SortField(String column) {
        this.column = column;
    }

    /**
     * The result column alias used in {@code ORDER BY}.
     *
     * @return a trusted identifier
     */
    public String column() {
        return column;
    }

    /**
     * Parses a request value against the whitelist.
     *
     * @param value request value, case-insensitive; {@code null} or blank selects REVENUE
     * @return the matching constant
     * @throws InvalidRequestException if the value is not allowed
     */
    public static SortField parse(String value) {
        if (value == null || value.isBlank()) {
            return REVENUE;
        }
        for (SortField f : values()) {
            if (f.name().equalsIgnoreCase(value.trim())) {
                return f;
            }
        }
        String allowed = Arrays.stream(values())
                .map(f -> f.name().toLowerCase(Locale.ROOT))
                .collect(Collectors.joining(", "));
        throw new InvalidRequestException("Invalid sort. Allowed: " + allowed);
    }

    /**
     * Parses a sort direction against the whitelist.
     *
     * @param value {@code asc} or {@code desc}, case-insensitive; {@code null} or blank selects desc
     * @return the SQL keyword {@code ASC} or {@code DESC}
     * @throws InvalidRequestException if the value is not allowed
     */
    public static String direction(String value) {
        if (value == null || value.isBlank() || value.trim().equalsIgnoreCase("desc")) {
            return "DESC";
        }
        if (value.trim().equalsIgnoreCase("asc")) {
            return "ASC";
        }
        throw new InvalidRequestException("Invalid direction. Allowed: asc, desc");
    }
}
