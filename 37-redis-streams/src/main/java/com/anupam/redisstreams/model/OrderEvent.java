package com.anupam.redisstreams.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The event carried in the {@code payload} field of a stream entry.
 *
 * @param orderId     business key, also used for idempotency
 * @param customerId  customer identifier
 * @param totalAmount order total
 * @param items       order lines
 * @param status      order status
 * @param createdAt   creation time
 * @author Anupam
 */
public record OrderEvent(
        String orderId,
        String customerId,
        BigDecimal totalAmount,
        List<OrderItem> items,
        String status,
        Instant createdAt) {
}
