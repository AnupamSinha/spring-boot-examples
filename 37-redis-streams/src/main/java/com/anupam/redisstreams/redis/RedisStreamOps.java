package com.anupam.redisstreams.redis;

import com.anupam.redisstreams.core.PendingEntry;
import com.anupam.redisstreams.core.PendingSummary;
import com.anupam.redisstreams.core.StreamEntry;
import com.anupam.redisstreams.core.StreamOps;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.Limit;
import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.PendingMessagesSummary;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@link StreamOps} on top of Spring Data Redis {@link StreamOperations}.
 *
 * @author Anupam
 */
public class RedisStreamOps implements StreamOps {

    private final StreamOperations<String, String, String> ops;

    /**
     * Creates the adapter.
     *
     * @param template string template whose connection is used
     */
    public RedisStreamOps(StringRedisTemplate template) {
        this.ops = template.opsForStream();
    }

    @Override
    public String add(String stream, Map<String, String> fields, Long maxLen) {
        MapRecord<String, String, String> record = StreamRecords.string(fields).withStreamKey(stream);
        RecordId id = maxLen == null
                ? ops.add(record)
                : ops.add(record, XAddOptions.maxlen(maxLen).approximateTrimming(true));
        return id == null ? null : id.getValue();
    }

    @Override
    public boolean createGroupIfAbsent(String stream, String group) {
        try {
            // Spring Data Redis issues XGROUP CREATE ... MKSTREAM, so the stream need not exist yet.
            // Offset "0": a new group also sees entries added before it was created.
            ops.createGroup(stream, ReadOffset.from("0"), group);
            return true;
        } catch (RuntimeException e) {
            if (isBusyGroup(e)) {
                return false;
            }
            throw e;
        }
    }

    /**
     * Tells whether the failure is Redis' BUSYGROUP reply (the group already exists).
     *
     * @param error the exception thrown by the client
     * @return {@code true} if any exception in the cause chain mentions BUSYGROUP
     */
    public static boolean isBusyGroup(Throwable error) {
        Throwable t = error;
        for (int depth = 0; t != null && depth < 10; depth++) {
            if (t.getMessage() != null && t.getMessage().contains("BUSYGROUP")) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    @Override
    public List<StreamEntry> readNew(String stream, String group, String consumer, int count) {
        List<MapRecord<String, String, String>> records = ops.read(
                Consumer.from(group, consumer),
                StreamReadOptions.empty().count(count),
                StreamOffset.create(stream, ReadOffset.lastConsumed()));
        return toEntries(records);
    }

    @Override
    public long ack(String stream, String group, String id) {
        Long acked = ops.acknowledge(stream, group, id);
        return acked == null ? 0 : acked;
    }

    @Override
    public long length(String stream) {
        Long size = ops.size(stream);
        return size == null ? 0 : size;
    }

    @Override
    public PendingSummary pendingSummary(String stream, String group) {
        PendingMessagesSummary summary = ops.pending(stream, group);
        if (summary == null || summary.getTotalPendingMessages() == 0) {
            return new PendingSummary(0, null, null, Map.of());
        }
        return new PendingSummary(summary.getTotalPendingMessages(), summary.minMessageId(),
                summary.maxMessageId(), summary.getPendingMessagesPerConsumer());
    }

    @Override
    public List<PendingEntry> pendingDetails(String stream, String group, int count) {
        return toPending(ops.pending(stream, group, Range.<String>unbounded(), count));
    }

    @Override
    public Optional<PendingEntry> pendingEntry(String stream, String group, String id) {
        return toPending(ops.pending(stream, group, Range.closed(id, id), 1)).stream().findFirst();
    }

    @Override
    public List<StreamEntry> claim(String stream, String group, String consumer, long minIdleMs, List<String> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        RecordId[] recordIds = ids.stream().map(RecordId::of).toArray(RecordId[]::new);
        return toEntries(ops.claim(stream, group, consumer, Duration.ofMillis(minIdleMs), recordIds));
    }

    @Override
    public List<StreamEntry> range(String stream, int count) {
        return toEntries(ops.range(stream, Range.<String>unbounded(), Limit.limit().count(count)));
    }

    private static List<StreamEntry> toEntries(List<MapRecord<String, String, String>> records) {
        if (records == null) {
            return List.of();
        }
        return records.stream()
                .map(r -> new StreamEntry(r.getId().getValue(), Map.copyOf(r.getValue())))
                .toList();
    }

    private static List<PendingEntry> toPending(PendingMessages messages) {
        if (messages == null) {
            return List.of();
        }
        return messages.stream().map(RedisStreamOps::toPending).toList();
    }

    private static PendingEntry toPending(PendingMessage m) {
        return new PendingEntry(m.getIdAsString(), m.getConsumerName(),
                m.getElapsedTimeSinceLastDelivery().toMillis(), m.getTotalDeliveryCount());
    }
}
