package com.anupam.replication.verify;

/**
 * Result of comparing one table on both databases.
 *
 * @param table  the table
 * @param result the outcome
 * @param source digest on the source, null if the table is missing there
 * @param target digest on the target, null if the table is missing there
 */
public record TableComparison(TableSpec table, Result result, TableDigest source, TableDigest target) {

    /** Outcome of comparing one table. */
    public enum Result {
        /** Same row count and same checksum. */
        MATCH,
        /** Different number of rows. */
        ROW_COUNT_MISMATCH,
        /** Same number of rows, different contents. */
        CHECKSUM_MISMATCH,
        /** The table exists on the target only. */
        MISSING_ON_SOURCE,
        /** The table exists on the source only. */
        MISSING_ON_TARGET,
        /** The table exists on neither database. */
        MISSING_ON_BOTH
    }

    /**
     * Returns whether this table matches.
     *
     * @return true for MATCH
     */
    public boolean matches() {
        return result == Result.MATCH;
    }
}
