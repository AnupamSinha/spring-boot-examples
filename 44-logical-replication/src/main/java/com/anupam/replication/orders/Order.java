package com.anupam.replication.orders;

import java.time.Instant;

/**
 * An order row.
 *
 * @param id         order id
 * @param userId     ordering user
 * @param status     order status
 * @param totalCents total in cents
 * @param createdAt  creation time
 */
public record Order(long id, long userId, String status, long totalCents, Instant createdAt) {
}
