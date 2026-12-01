package com.anupam.pg17.info;

/**
 * Selected columns of {@code pg_stat_checkpointer}.
 *
 * @param numTimed       checkpoints triggered by the timeout
 * @param numRequested   checkpoints that were requested
 * @param buffersWritten buffers written during checkpoints and restartpoints
 * @param writeTimeMs    time spent writing files, milliseconds
 * @param syncTimeMs     time spent syncing files, milliseconds
 */
public record CheckpointerStats(long numTimed, long numRequested, long buffersWritten,
                                double writeTimeMs, double syncTimeMs) {
}
