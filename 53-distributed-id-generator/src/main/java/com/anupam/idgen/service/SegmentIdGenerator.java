package com.anupam.idgen.service;

/**
 * Hands out sequential IDs for one business tag from segments reserved in a {@link SegmentStore}
 * (the Leaf / hi-lo idea). One store call serves {@code segmentSize} IDs. Unused IDs of a segment
 * are lost when the instance stops, so gaps are expected. IDs are unique across instances that
 * share a store, but only loosely time-ordered between them.
 *
 * @author Anupam
 */
public class SegmentIdGenerator {

    private final SegmentStore store;
    private final String bizTag;
    private final int segmentSize;

    private long next = 0;   // next ID to hand out
    private long limit = 0;  // first ID beyond the current segment

    /**
     * Creates a generator.
     *
     * @param store       backing store
     * @param bizTag      counter name
     * @param segmentSize IDs reserved per store call, greater than zero
     * @throws IllegalArgumentException if segmentSize is not positive
     */
    public SegmentIdGenerator(SegmentStore store, String bizTag, int segmentSize) {
        if (segmentSize <= 0) {
            throw new IllegalArgumentException("segmentSize must be positive");
        }
        this.store = store;
        this.bizTag = bizTag;
        this.segmentSize = segmentSize;
    }

    /**
     * Returns the next ID, reserving a new segment when the current one is used up.
     *
     * @return a unique ID
     */
    public synchronized long nextId() {
        if (next >= limit) {
            long newMax = store.allocate(bizTag, segmentSize);
            limit = newMax;
            next = newMax - segmentSize;
        }
        return next++;
    }
}
