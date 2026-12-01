package com.anupam.redisstreams.core;

import java.util.Map;

/**
 * The summary form of XPENDING.
 *
 * @param total       number of pending entries in the group
 * @param minId       smallest pending ID, or {@code null} if nothing is pending
 * @param maxId       largest pending ID, or {@code null} if nothing is pending
 * @param perConsumer pending count per consumer name
 * @author Anupam
 */
public record PendingSummary(long total, String minId, String maxId, Map<String, Long> perConsumer) {
}
