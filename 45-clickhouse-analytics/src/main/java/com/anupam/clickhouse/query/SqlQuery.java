package com.anupam.clickhouse.query;

import java.util.List;

/**
 * A SQL statement with positional {@code ?} parameters.
 *
 * @param sql  statement text; any identifier in it comes from a whitelisting enum
 * @param args values for the {@code ?} placeholders, in order
 */
public record SqlQuery(String sql, List<Object> args) {

    /** Copies the arguments so the record is immutable. */
    public SqlQuery {
        args = List.copyOf(args);
    }
}
