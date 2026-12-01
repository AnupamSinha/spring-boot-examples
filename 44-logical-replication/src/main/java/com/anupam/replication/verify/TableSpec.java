package com.anupam.replication.verify;

import java.util.regex.Pattern;

/**
 * A table to verify. Names are restricted to lower-case identifiers because they are placed into SQL text
 * (identifiers cannot be bound as parameters).
 *
 * @param schema schema name
 * @param name   table name
 */
public record TableSpec(String schema, String name) {

    private static final Pattern IDENTIFIER = Pattern.compile("[a-z_][a-z0-9_]{0,62}");

    /**
     * Validates the names.
     *
     * @throws IllegalArgumentException if a name is not a plain lower-case identifier
     */
    public TableSpec {
        if (schema == null || !IDENTIFIER.matcher(schema).matches()) {
            throw new IllegalArgumentException("Invalid schema name: " + schema);
        }
        if (name == null || !IDENTIFIER.matcher(name).matches()) {
            throw new IllegalArgumentException("Invalid table name: " + name);
        }
    }

    /**
     * Parses {@code schema.table}, or {@code table} for schema public.
     *
     * @param qualified the text to parse
     * @return the table
     */
    public static TableSpec parse(String qualified) {
        String trimmed = qualified.trim();
        int dot = trimmed.indexOf('.');
        return dot < 0 ? new TableSpec("public", trimmed)
                : new TableSpec(trimmed.substring(0, dot), trimmed.substring(dot + 1));
    }

    /**
     * Returns the schema-qualified name.
     *
     * @return {@code schema.name}
     */
    public String qualified() {
        return schema + "." + name;
    }
}
