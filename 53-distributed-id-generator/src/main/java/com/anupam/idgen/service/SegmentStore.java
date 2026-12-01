package com.anupam.idgen.service;

/**
 * Storage backing segment allocation. An implementation must make {@link #allocate} atomic
 * across all callers. For PostgreSQL that is a single
 * {@code UPDATE id_alloc SET max_id = max_id + ? WHERE biz_tag = ? RETURNING max_id} statement.
 *
 * @author Anupam
 */
public interface SegmentStore {

    /**
     * Reserves a block of IDs for a business tag.
     *
     * @param bizTag the counter to advance
     * @param size   number of IDs to reserve, greater than zero
     * @return the new maximum; the reserved block is {@code [newMax - size, newMax)}
     */
    long allocate(String bizTag, int size);
}
