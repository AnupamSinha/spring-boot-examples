package com.anupam.idgen.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-process {@link SegmentStore}. Counters start at 0 and are lost on restart, so it suits
 * tests and demos, not sharing a counter between processes.
 *
 * @author Anupam
 */
public class InMemorySegmentStore implements SegmentStore {

    private final Map<String, AtomicLong> counters = new ConcurrentHashMap<>();

    /**
     * {@inheritDoc}
     *
     * @throws IllegalArgumentException if size is not positive
     */
    @Override
    public long allocate(String bizTag, int size) {
        if (size <= 0) {
            throw new IllegalArgumentException("size must be positive");
        }
        return counters.computeIfAbsent(bizTag, k -> new AtomicLong()).addAndGet(size);
    }
}
