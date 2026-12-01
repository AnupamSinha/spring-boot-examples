package com.anupam.jpavsjooq.springdatajdbc;

import java.time.OffsetDateTime;
import java.util.Set;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

/**
 * Read-side aggregate for the {@code orders} table: the order together with its items. An
 * aggregate is loaded completely or not at all. This type is only used for reading; saving it
 * would delete and re-insert the items.
 *
 * @param id         order id
 * @param customerId owning customer id
 * @param status     order status
 * @param totalCents order total in cents
 * @param createdAt  creation time
 * @param version    optimistic locking version
 * @param items      order items
 * @author Anupam
 */
@Table("orders")
public record OrderWithItems(@Id Long id, Long customerId, String status, long totalCents,
                             OffsetDateTime createdAt, Long version,
                             @MappedCollection(idColumn = "order_id") Set<OrderItemRow> items) {
}
