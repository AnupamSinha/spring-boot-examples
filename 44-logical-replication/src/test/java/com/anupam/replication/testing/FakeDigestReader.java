package com.anupam.replication.testing;

import com.anupam.replication.verify.TableDigest;
import com.anupam.replication.verify.TableDigestReader;
import com.anupam.replication.verify.TableSpec;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** {@link TableDigestReader} backed by a map. */
public final class FakeDigestReader implements TableDigestReader {

    private final Map<String, TableDigest> digests = new HashMap<>();

    /**
     * Sets the digest of a table.
     *
     * @param qualified {@code schema.table}
     * @param rows      row count
     * @param checksum  checksum text
     * @return this
     */
    public FakeDigestReader with(String qualified, long rows, String checksum) {
        digests.put(qualified, new TableDigest(rows, checksum));
        return this;
    }

    @Override
    public Optional<TableDigest> read(TableSpec table) {
        return Optional.ofNullable(digests.get(table.qualified()));
    }
}
