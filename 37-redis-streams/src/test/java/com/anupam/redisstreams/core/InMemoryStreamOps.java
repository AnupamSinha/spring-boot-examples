package com.anupam.redisstreams.core;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * In-memory model of the stream semantics the application relies on: entries get increasing IDs,
 * XREADGROUP {@code >} moves entries into the pending list, XACK removes them, XCLAIM transfers
 * entries idle for long enough and increments their delivery count.
 *
 * <p>This is a fake written for tests. It is not Redis and proves nothing about Redis itself.
 *
 * @author Anupam
 */
public class InMemoryStreamOps implements StreamOps {

    private static final class Pending {
        String consumer;
        long deliveredAtMs;
        long deliveryCount;
    }

    private static final class Group {
        long lastDelivered = 0;
        final TreeMap<Long, Pending> pending = new TreeMap<>();
    }

    private final Clock clock;
    private final Map<String, TreeMap<Long, StreamEntry>> streams = new HashMap<>();
    private final Map<String, Long> sequences = new HashMap<>();
    private final Map<String, Group> groups = new HashMap<>();

    /**
     * Creates the fake.
     *
     * @param clock clock that drives idle times
     */
    public InMemoryStreamOps(Clock clock) {
        this.clock = clock;
    }

    private static long seq(String id) {
        return Long.parseLong(id.substring(0, id.indexOf('-')));
    }

    private Group group(String stream, String group) {
        Group g = groups.get(stream + "\0" + group);
        if (g == null) {
            throw new IllegalStateException("NOGROUP " + group + " on " + stream);
        }
        return g;
    }

    @Override
    public String add(String stream, Map<String, String> fields, Long maxLen) {
        long next = sequences.merge(stream, 1L, Long::sum);
        TreeMap<Long, StreamEntry> entries = streams.computeIfAbsent(stream, s -> new TreeMap<>());
        String id = next + "-0";
        entries.put(next, new StreamEntry(id, new LinkedHashMap<>(fields)));
        while (maxLen != null && entries.size() > maxLen) {
            entries.pollFirstEntry();
        }
        return id;
    }

    @Override
    public boolean createGroupIfAbsent(String stream, String group) {
        streams.computeIfAbsent(stream, s -> new TreeMap<>());
        return groups.putIfAbsent(stream + "\0" + group, new Group()) == null;
    }

    @Override
    public List<StreamEntry> readNew(String stream, String group, String consumer, int count) {
        Group g = group(stream, group);
        List<StreamEntry> out = new ArrayList<>();
        for (StreamEntry e : streams.getOrDefault(stream, new TreeMap<>()).tailMap(g.lastDelivered, false).values()) {
            if (out.size() >= count) {
                break;
            }
            Pending p = new Pending();
            p.consumer = consumer;
            p.deliveredAtMs = clock.millis();
            p.deliveryCount = 1;
            g.pending.put(seq(e.id()), p);
            g.lastDelivered = seq(e.id());
            out.add(e);
        }
        return out;
    }

    @Override
    public long ack(String stream, String group, String id) {
        return group(stream, group).pending.remove(seq(id)) == null ? 0 : 1;
    }

    @Override
    public long length(String stream) {
        return streams.getOrDefault(stream, new TreeMap<>()).size();
    }

    @Override
    public PendingSummary pendingSummary(String stream, String group) {
        Group g = group(stream, group);
        if (g.pending.isEmpty()) {
            return new PendingSummary(0, null, null, Map.of());
        }
        Map<String, Long> per = new TreeMap<>();
        g.pending.values().forEach(p -> per.merge(p.consumer, 1L, Long::sum));
        return new PendingSummary(g.pending.size(), g.pending.firstKey() + "-0", g.pending.lastKey() + "-0", per);
    }

    @Override
    public List<PendingEntry> pendingDetails(String stream, String group, int count) {
        return group(stream, group).pending.entrySet().stream()
                .limit(count)
                .map(e -> toRow(e.getKey(), e.getValue()))
                .toList();
    }

    @Override
    public Optional<PendingEntry> pendingEntry(String stream, String group, String id) {
        Pending p = group(stream, group).pending.get(seq(id));
        return p == null ? Optional.empty() : Optional.of(toRow(seq(id), p));
    }

    private PendingEntry toRow(long seq, Pending p) {
        return new PendingEntry(seq + "-0", p.consumer, clock.millis() - p.deliveredAtMs, p.deliveryCount);
    }

    @Override
    public List<StreamEntry> claim(String stream, String group, String consumer, long minIdleMs, List<String> ids) {
        Group g = group(stream, group);
        List<StreamEntry> out = new ArrayList<>();
        for (String id : ids) {
            Pending p = g.pending.get(seq(id));
            StreamEntry entry = streams.getOrDefault(stream, new TreeMap<>()).get(seq(id));
            if (p == null || entry == null || clock.millis() - p.deliveredAtMs < minIdleMs) {
                continue;
            }
            p.consumer = consumer;
            p.deliveredAtMs = clock.millis();
            p.deliveryCount++;
            out.add(entry);
        }
        return out;
    }

    @Override
    public List<StreamEntry> range(String stream, int count) {
        return streams.getOrDefault(stream, new TreeMap<>()).values().stream().limit(count).toList();
    }
}
