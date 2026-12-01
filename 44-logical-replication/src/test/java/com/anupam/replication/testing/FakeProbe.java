package com.anupam.replication.testing;

import com.anupam.replication.replication.LagSample;
import com.anupam.replication.replication.Lsn;
import com.anupam.replication.replication.ReplicationProbe;
import com.anupam.replication.routing.Database;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Scripted {@link ReplicationProbe}: returns queued readings per slot and repeats the last one. */
public final class FakeProbe implements ReplicationProbe {

    private final Lsn currentLsn;
    private final Map<String, Deque<Optional<LagSample>>> scripts = new HashMap<>();
    private final Map<String, Optional<LagSample>> last = new HashMap<>();
    private int samples;

    /**
     * Creates a probe.
     *
     * @param currentLsn what {@link #currentLsn} returns
     */
    public FakeProbe(Lsn currentLsn) {
        this.currentLsn = currentLsn;
    }

    /**
     * Queues a reading for a slot.
     *
     * @param slot    slot name
     * @param reading the reading, empty for "slot does not exist"
     * @return this
     */
    public FakeProbe queue(String slot, Optional<LagSample> reading) {
        scripts.computeIfAbsent(slot, s -> new ArrayDeque<>()).add(reading);
        return this;
    }

    /**
     * Returns how many times a slot was read.
     *
     * @return number of {@link #sample} calls
     */
    public int samples() {
        return samples;
    }

    @Override
    public Lsn currentLsn(Database publisher) {
        return currentLsn;
    }

    @Override
    public Optional<LagSample> sample(Database publisher, String slotName) {
        samples++;
        Deque<Optional<LagSample>> queue = scripts.get(slotName);
        if (queue != null && !queue.isEmpty()) {
            last.put(slotName, queue.poll());
        }
        return last.getOrDefault(slotName, Optional.empty());
    }

    /**
     * Builds a reading of an active, healthy slot.
     *
     * @param slot      slot name
     * @param current   server position
     * @param confirmed position the subscriber confirmed
     * @return the reading
     */
    public static LagSample active(String slot, String current, String confirmed) {
        return new LagSample(slot, true, "reserved", Lsn.parse(current), Lsn.parse("0/1000"), Lsn.parse(confirmed), null);
    }
}
