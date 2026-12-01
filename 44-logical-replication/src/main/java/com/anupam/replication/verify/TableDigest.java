package com.anupam.replication.verify;

/**
 * Row count and checksum of one table on one database.
 *
 * @param rowCount number of rows
 * @param checksum order-independent checksum of the row contents, as text
 */
public record TableDigest(long rowCount, String checksum) {
}
