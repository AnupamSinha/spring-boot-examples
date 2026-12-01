package com.anupam.replication.verify;

import com.anupam.replication.verify.TableComparison.Result;
import java.util.Optional;

/** Compares the digests of one table taken on the two databases. Pure logic. */
public final class DigestComparator {

    private DigestComparator() {
    }

    /**
     * Compares one table.
     *
     * @param table  the table
     * @param source digest on the source, empty if the table does not exist there
     * @param target digest on the target, empty if the table does not exist there
     * @return the comparison; a differing row count is reported before a differing checksum
     */
    public static TableComparison compare(TableSpec table, Optional<TableDigest> source, Optional<TableDigest> target) {
        TableDigest s = source.orElse(null);
        TableDigest t = target.orElse(null);
        Result result;
        if (s == null && t == null) {
            result = Result.MISSING_ON_BOTH;
        } else if (s == null) {
            result = Result.MISSING_ON_SOURCE;
        } else if (t == null) {
            result = Result.MISSING_ON_TARGET;
        } else if (s.rowCount() != t.rowCount()) {
            result = Result.ROW_COUNT_MISMATCH;
        } else if (!s.checksum().equals(t.checksum())) {
            result = Result.CHECKSUM_MISMATCH;
        } else {
            result = Result.MATCH;
        }
        return new TableComparison(table, result, s, t);
    }
}
