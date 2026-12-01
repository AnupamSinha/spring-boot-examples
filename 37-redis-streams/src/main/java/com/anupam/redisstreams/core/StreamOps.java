package com.anupam.redisstreams.core;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The small set of stream operations the application needs. The Redis implementation is
 * {@code RedisStreamOps}; tests use an in-memory fake so retry, claim and idempotency logic
 * runs without Redis.
 *
 * @author Anupam
 */
public interface StreamOps {

    /**
     * XADD, optionally trimming with {@code MAXLEN ~}.
     *
     * @param stream stream key
     * @param fields field/value pairs
     * @param maxLen approximate maximum length, or {@code null} for no trimming
     * @return the entry ID assigned by Redis
     */
    String add(String stream, Map<String, String> fields, Long maxLen);

    /**
     * XGROUP CREATE with MKSTREAM. A group that already exists (BUSYGROUP) is not an error.
     *
     * @param stream stream key
     * @param group  group name
     * @return {@code true} if the group was created, {@code false} if it already existed
     */
    boolean createGroupIfAbsent(String stream, String group);

    /**
     * XREADGROUP with the {@code >} ID, without blocking: entries never delivered to this group.
     * Returned entries enter the group's pending list.
     *
     * @param stream   stream key
     * @param group    group name
     * @param consumer consumer name
     * @param count    maximum number of entries
     * @return the entries, possibly empty
     */
    List<StreamEntry> readNew(String stream, String group, String consumer, int count);

    /**
     * XACK.
     *
     * @param stream stream key
     * @param group  group name
     * @param id     entry ID
     * @return number of entries removed from the pending list (0 or 1)
     */
    long ack(String stream, String group, String id);

    /**
     * XLEN.
     *
     * @param stream stream key
     * @return number of entries
     */
    long length(String stream);

    /**
     * XPENDING (summary form).
     *
     * @param stream stream key
     * @param group  group name
     * @return the summary
     */
    PendingSummary pendingSummary(String stream, String group);

    /**
     * XPENDING (extended form) over the whole ID range.
     *
     * @param stream stream key
     * @param group  group name
     * @param count  maximum number of rows
     * @return pending entries in ID order
     */
    List<PendingEntry> pendingDetails(String stream, String group, int count);

    /**
     * XPENDING for one ID.
     *
     * @param stream stream key
     * @param group  group name
     * @param id     entry ID
     * @return the row, or empty if the entry is not pending
     */
    Optional<PendingEntry> pendingEntry(String stream, String group, String id);

    /**
     * XCLAIM. Only entries idle for at least {@code minIdleMs} change owner, and their delivery
     * count is incremented.
     *
     * @param stream    stream key
     * @param group     group name
     * @param consumer  the new owner
     * @param minIdleMs minimum idle time in milliseconds
     * @param ids       candidate IDs
     * @return the entries that were claimed
     */
    List<StreamEntry> claim(String stream, String group, String consumer, long minIdleMs, List<String> ids);

    /**
     * XRANGE {@code - +} with a count, oldest first.
     *
     * @param stream stream key
     * @param count  maximum number of entries
     * @return the entries
     */
    List<StreamEntry> range(String stream, int count);
}
