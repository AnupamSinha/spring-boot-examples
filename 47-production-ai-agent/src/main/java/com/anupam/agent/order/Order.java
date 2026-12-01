package com.anupam.agent.order;

import java.time.LocalDateTime;

/**
 * An order row.
 *
 * @param id         order id
 * @param customerId owner of the order
 * @param status     PENDING, PAID, SHIPPED or CANCELLED
 * @param totalCents order total in cents
 * @param createdAt  creation time
 */
public record Order(long id, String customerId, String status, long totalCents, LocalDateTime createdAt) {
}
