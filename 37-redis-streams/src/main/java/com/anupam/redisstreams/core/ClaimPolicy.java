package com.anupam.redisstreams.core;

import java.util.List;

/**
 * Chooses which pending entries a recovery pass tries to claim: those idle for at least
 * {@code minIdleMs}, at most {@code maxBatch} per pass, in the order given. Redis re-checks the
 * idle time on XCLAIM, so an entry that became active in between is not taken.
 *
 * @param minIdleMs minimum idle time in milliseconds
 * @param maxBatch  maximum entries per pass
 * @author Anupam
 */
public record ClaimPolicy(long minIdleMs, int maxBatch) {

    /**
     * Validates the settings.
     *
     * @param minIdleMs minimum idle time in milliseconds, not negative
     * @param maxBatch  maximum entries per pass, at least 1
     */
    public ClaimPolicy {
        if (minIdleMs < 0 || maxBatch < 1) {
            throw new IllegalArgumentException("minIdleMs must be >= 0 and maxBatch >= 1");
        }
    }

    /**
     * Selects the IDs to claim.
     *
     * @param pending pending rows
     * @return IDs of the claimable rows
     */
    public List<String> select(List<PendingEntry> pending) {
        return pending.stream()
                .filter(p -> p.idleMs() >= minIdleMs)
                .limit(maxBatch)
                .map(PendingEntry::id)
                .toList();
    }
}
