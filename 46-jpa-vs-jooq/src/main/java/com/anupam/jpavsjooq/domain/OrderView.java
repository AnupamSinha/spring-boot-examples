package com.anupam.jpavsjooq.domain;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Read model of one order with its customer's email and its items (ordered by item id).
 *
 * @param id            order id
 * @param customerId    owning customer id
 * @param customerEmail owning customer's email
 * @param status        order status
 * @param totalCents    order total in cents
 * @param createdAt     creation time (normalised to UTC)
 * @param version       optimistic locking version
 * @param items         order items, ordered by id
 * @author Anupam
 */
public record OrderView(long id, long customerId, String customerEmail, String status,
                        long totalCents, OffsetDateTime createdAt, long version,
                        List<OrderItemView> items) {

    /** Normalises {@code createdAt} to UTC and makes {@code items} immutable. */
    public OrderView {
        createdAt = Times.utc(createdAt);
        items = List.copyOf(items);
    }
}
