package com.anupam.replication.verify;

import java.util.ArrayList;
import java.util.List;

/**
 * Compares configured tables between the source and the target through two {@link TableDigestReader}s.
 */
public class VerificationService {

    private final TableDigestReader source;
    private final TableDigestReader target;
    private final List<TableSpec> tables;

    /**
     * Creates the service.
     *
     * @param source reader for the source database
     * @param target reader for the target database
     * @param tables tables to compare
     */
    public VerificationService(TableDigestReader source, TableDigestReader target, List<TableSpec> tables) {
        this.source = source;
        this.target = target;
        this.tables = List.copyOf(tables);
    }

    /**
     * Compares every configured table. Only meaningful while writes to both databases are stopped or after
     * replication has caught up; otherwise a difference may just be lag.
     *
     * @return the report
     */
    public VerificationReport verify() {
        List<TableComparison> comparisons = new ArrayList<>();
        for (TableSpec table : tables) {
            comparisons.add(DigestComparator.compare(table, source.read(table), target.read(table)));
        }
        return new VerificationReport(comparisons);
    }
}
