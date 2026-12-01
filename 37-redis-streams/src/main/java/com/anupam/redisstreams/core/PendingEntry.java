package com.anupam.redisstreams.core;

/**
 * One row of the detailed XPENDING output.
 *
 * @param id            entry ID
 * @param consumer      consumer that currently owns the entry
 * @param idleMs        milliseconds since the entry was last delivered to any consumer
 * @param deliveryCount how many times the entry has been delivered (XREADGROUP or XCLAIM)
 * @author Anupam
 */
public record PendingEntry(String id, String consumer, long idleMs, long deliveryCount) {
}
