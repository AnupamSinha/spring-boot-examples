package com.anupam.replication.verify;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Comparison of all configured tables.
 *
 * @param tables one entry per table
 */
public record VerificationReport(List<TableComparison> tables) {

    /**
     * Returns whether every table matches. An empty report is not consistent: verifying nothing proves nothing.
     *
     * @return true if there is at least one table and all match
     */
    public boolean consistent() {
        return !tables.isEmpty() && tables.stream().allMatch(TableComparison::matches);
    }

    /**
     * Summarises the differences.
     *
     * @return {@code ok} or a list of the tables that differ and how
     */
    public String summary() {
        if (tables.isEmpty()) {
            return "no tables configured";
        }
        String problems = tables.stream()
                .filter(c -> !c.matches())
                .map(c -> c.table().qualified() + ": " + c.result())
                .collect(Collectors.joining(", "));
        return problems.isEmpty() ? "ok" : problems;
    }
}
