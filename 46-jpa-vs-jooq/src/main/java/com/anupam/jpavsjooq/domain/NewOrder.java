package com.anupam.jpavsjooq.domain;

import java.time.OffsetDateTime;

/**
 * Input for batch inserts.
 *
 * @param customerId owning customer id
 * @param status     order status
 * @param totalCents order total in cents
 * @param createdAt  creation time
 * @author Anupam
 */
public record NewOrder(long customerId, String status, long totalCents, OffsetDateTime createdAt) {
}
