package com.anupam.taskqueue.redis;

import java.util.List;

/**
 * Redis key names. Every key shares one prefix; with a hash tag such as {@code {tq}} all keys map to
 * one Redis Cluster slot, which multi-key Lua scripts require.
 *
 * <pre>
 * prefix:ready:high|normal|low   LIST  task ids, LPUSH on the left, workers pop from the right
 * prefix:processing              LIST  ids leased to workers (LMOVE target)
 * prefix:deadlines               ZSET  id -> lease deadline in ms
 * prefix:delayed                 ZSET  id -> time the task becomes ready, in ms
 * prefix:tasks                   HASH  id -> task JSON
 * prefix:priority                HASH  id -> 1|2|3
 * prefix:attempts                HASH  id -> times claimed
 * prefix:dead                    ZSET  id -> failure time in ms
 * prefix:dead:data               HASH  id -> dead-letter JSON
 * prefix:idem:KEY                STRING task id, with TTL
 * </pre>
 *
 * @author Anupam
 */
public record RedisKeys(String prefix) {

    /**
     * Ready list for a priority slot.
     *
     * @param slot 1 (HIGH), 2 (NORMAL) or 3 (LOW)
     * @return key name
     */
    public String ready(int slot) {
        return prefix + ":ready:" + switch (slot) {
            case 1 -> "high";
            case 2 -> "normal";
            case 3 -> "low";
            default -> throw new IllegalArgumentException("slot " + slot);
        };
    }

    /**
     * The three ready lists, HIGH first.
     *
     * @return key names
     */
    public List<String> readyLists() {
        return List.of(ready(1), ready(2), ready(3));
    }

    /**
     * Processing list.
     *
     * @return key name
     */
    public String processing() {
        return prefix + ":processing";
    }

    /**
     * Lease deadlines.
     *
     * @return key name
     */
    public String deadlines() {
        return prefix + ":deadlines";
    }

    /**
     * Delayed set.
     *
     * @return key name
     */
    public String delayed() {
        return prefix + ":delayed";
    }

    /**
     * Task JSON by id.
     *
     * @return key name
     */
    public String tasks() {
        return prefix + ":tasks";
    }

    /**
     * Priority slot by id.
     *
     * @return key name
     */
    public String priority() {
        return prefix + ":priority";
    }

    /**
     * Claim counter by id.
     *
     * @return key name
     */
    public String attempts() {
        return prefix + ":attempts";
    }

    /**
     * Dead-letter ids ordered by failure time.
     *
     * @return key name
     */
    public String dead() {
        return prefix + ":dead";
    }

    /**
     * Dead-letter JSON by id.
     *
     * @return key name
     */
    public String deadData() {
        return prefix + ":dead:data";
    }

    /**
     * Idempotency marker for a caller-supplied key.
     *
     * @param key the idempotency key
     * @return key name
     */
    public String idempotency(String key) {
        return prefix + ":idem:" + key;
    }
}
