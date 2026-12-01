package com.anupam.jpavsjooq.domain;

import java.time.OffsetDateTime;

/**
 * Flat read model of an order with its customer's email, used by list, search and paging queries.
 *
 * @param id            order id
 * @param customerId    owning customer id
 * @param customerEmail owning customer's email
 * @param status        order status
 * @param totalCents    order total in cents
 * @param createdAt     creation time (normalised to UTC)
 * @author Anupam
 */
public record OrderRow(long id, long customerId, String customerEmail, String status,
                       long totalCents, OffsetDateTime createdAt) {

    /** Normalises {@code createdAt} to UTC. */
    public OrderRow {
        createdAt = Times.utc(createdAt);
    }
}
