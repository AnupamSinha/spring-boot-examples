package com.anupam.duckdb.export;

import java.util.Locale;

import com.anupam.duckdb.query.InvalidRequestException;

/**
 * The result sets a client may export. The SQL of each constant is fixed and contains exactly
 * one {@code ?} placeholder (the source file path); a client chooses a constant, never SQL.
 */
public enum ExportDataset {

    /** Revenue and order count per country. */
    REVENUE_BY_COUNTRY("SELECT country, count(*) AS orders, CAST(sum(amount_cents) AS BIGINT) AS revenue_cents "
            + "FROM %s GROUP BY country ORDER BY country"),

    /** Revenue and order count per category. */
    REVENUE_BY_CATEGORY("SELECT category, count(*) AS orders, CAST(sum(amount_cents) AS BIGINT) AS revenue_cents "
            + "FROM %s GROUP BY category ORDER BY category"),

    /** Revenue per day. */
    DAILY_REVENUE("SELECT CAST(created_at AS DATE) AS day, count(*) AS orders, "
            + "CAST(sum(amount_cents) AS BIGINT) AS revenue_cents "
            + "FROM %s GROUP BY 1 ORDER BY 1");

    private final String template;

    ExportDataset(String template) {
        this.template = template;
    }

    /**
     * The SELECT statement for a source relation.
     *
     * @param relation trusted SQL fragment from {@code Source#relation()}
     * @return the SQL text with one {@code ?} placeholder
     */
    public String sql(String relation) {
        return template.formatted(relation);
    }

    /**
     * Parses a request value against the whitelist.
     *
     * @param value request value, case-insensitive; {@code -} and {@code _} are interchangeable
     * @return the matching constant
     * @throws InvalidRequestException if the value is not allowed
     */
    public static ExportDataset parse(String value) {
        if (value != null) {
            String normalized = value.trim().toUpperCase(Locale.ROOT).replace('-', '_');
            for (ExportDataset d : values()) {
                if (d.name().equals(normalized)) {
                    return d;
                }
            }
        }
        throw new InvalidRequestException("Unknown dataset. Allowed: revenue-by-country, revenue-by-category, daily-revenue");
    }
}
