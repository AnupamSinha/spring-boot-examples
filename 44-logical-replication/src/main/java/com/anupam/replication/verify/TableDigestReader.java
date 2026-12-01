package com.anupam.replication.verify;

import java.util.Optional;

/** Reads the {@link TableDigest} of tables on one database. */
public interface TableDigestReader {

    /**
     * Reads the digest of a table.
     *
     * @param table the table
     * @return the digest, or empty if the table does not exist on this database
     */
    Optional<TableDigest> read(TableSpec table);
}
