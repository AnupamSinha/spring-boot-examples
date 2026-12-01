package com.anupam.duckdb.query;

import java.util.Locale;

/**
 * The file format an analytical query reads. The SQL fragment is fixed per constant; the file
 * path is always passed as a bound parameter.
 */
public enum Source {

    /** Columnar Parquet file, read with {@code read_parquet}. */
    PARQUET("read_parquet(?)", "sales.parquet"),

    /** CSV file with a header, read with {@code read_csv_auto}. */
    CSV("read_csv_auto(?)", "sales.csv");

    private final String relation;
    private final String fileName;

    Source(String relation, String fileName) {
        this.relation = relation;
        this.fileName = fileName;
    }

    /**
     * SQL table function with one {@code ?} placeholder for the file path.
     *
     * @return the SQL fragment
     */
    public String relation() {
        return relation;
    }

    /**
     * Name of the generated sample file for this format.
     *
     * @return the file name inside the data directory
     */
    public String fileName() {
        return fileName;
    }

    /**
     * Parses a request value against the whitelist.
     *
     * @param value request value, case-insensitive; {@code null} or blank selects PARQUET
     * @return the matching constant
     * @throws InvalidRequestException if the value is not a known source
     */
    public static Source parse(String value) {
        if (value == null || value.isBlank()) {
            return PARQUET;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("Unknown source '" + abbreviate(value)
                    + "'. Allowed: parquet, csv");
        }
    }

    static String abbreviate(String value) {
        return value.length() <= 40 ? value : value.substring(0, 40) + "...";
    }
}
