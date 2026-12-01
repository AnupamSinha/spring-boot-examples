package com.anupam.replication.replication;

import com.anupam.replication.routing.Database;
import java.util.List;

/**
 * Copies sequence positions from the database that is being left to the one that is being entered.
 * Logical replication replicates the rows of serial and identity columns but not the sequences behind
 * them, so without this step the first insert on the new primary reuses an id that already exists.
 */
public interface SequenceSynchronizer {

    /**
     * Sets every sequence on {@code to} to the value of the same sequence on {@code from}, plus a margin.
     * Call it only after writes to {@code from} have stopped.
     *
     * @param from the database being left
     * @param to   the database being entered
     * @return what was set, one entry per sequence
     */
    List<SequenceSync> synchronize(Database from, Database to);

    /**
     * One sequence that was moved.
     *
     * @param sequence   schema-qualified sequence name
     * @param fromValue  last_value on the departing database
     * @param setTo      value set on the entering database
     */
    record SequenceSync(String sequence, long fromValue, long setTo) {
    }

    /**
     * Computes the value to set: the source's last value plus the margin, but never above the sequence maximum.
     *
     * @param lastValue the last value of the sequence on the departing database
     * @param maxValue  the maximum value of the sequence
     * @param margin    how far above the last value to set it
     * @return the value for setval
     */
    static long targetValue(long lastValue, long maxValue, long margin) {
        if (margin >= maxValue || lastValue > maxValue - margin) {
            return maxValue;
        }
        return lastValue + margin;
    }
}
