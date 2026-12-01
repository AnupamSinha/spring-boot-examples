package com.anupam.idgen.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link SegmentIdGenerator} with {@link InMemorySegmentStore}.
 *
 * @author Anupam
 */
class SegmentIdGeneratorTest {

    /** Verifies sequential IDs and exactly one store call per segment. */
    @Test
    void shouldAllocateOneSegmentPerSegmentSizeIds() {
        AtomicInteger calls = new AtomicInteger();
        InMemorySegmentStore delegate = new InMemorySegmentStore();
        SegmentStore counting = (tag, size) -> {
            calls.incrementAndGet();
            return delegate.allocate(tag, size);
        };
        SegmentIdGenerator gen = new SegmentIdGenerator(counting, "order", 100);
        for (int i = 0; i < 250; i++) {
            assertThat(gen.nextId()).isEqualTo(i);
        }
        assertThat(calls.get()).isEqualTo(3);
    }

    /** Verifies two instances sharing a store get disjoint ranges. */
    @Test
    void shouldGiveDisjointRangesToInstances() {
        SegmentStore store = new InMemorySegmentStore();
        SegmentIdGenerator a = new SegmentIdGenerator(store, "order", 10);
        SegmentIdGenerator b = new SegmentIdGenerator(store, "order", 10);
        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            assertThat(ids.add(a.nextId())).isTrue();
            assertThat(ids.add(b.nextId())).isTrue();
        }
        assertThat(ids).hasSize(200);
    }

    /** Verifies business tags have independent counters. */
    @Test
    void shouldKeepSeparateCountersPerTag() {
        SegmentStore store = new InMemorySegmentStore();
        assertThat(new SegmentIdGenerator(store, "order", 5).nextId()).isZero();
        assertThat(new SegmentIdGenerator(store, "user", 5).nextId()).isZero();
    }

    /** Verifies uniqueness when many threads share one generator. */
    @Test
    void shouldBeUniqueUnderConcurrency() throws Exception {
        SegmentIdGenerator gen = new SegmentIdGenerator(new InMemorySegmentStore(), "order", 50);
        int threads = 16;
        int perThread = 5_000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<List<Long>>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    List<Long> ids = new ArrayList<>(perThread);
                    for (int i = 0; i < perThread; i++) {
                        ids.add(gen.nextId());
                    }
                    return ids;
                }));
            }
            Set<Long> all = new HashSet<>();
            for (Future<List<Long>> f : futures) {
                all.addAll(f.get());
            }
            assertThat(all).hasSize(threads * perThread);
        } finally {
            pool.shutdownNow();
        }
    }

    /** Verifies invalid sizes are rejected. */
    @Test
    void shouldRejectInvalidSegmentSize() {
        assertThatThrownBy(() -> new SegmentIdGenerator(new InMemorySegmentStore(), "x", 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InMemorySegmentStore().allocate("x", -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
