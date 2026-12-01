package com.anupam.jpavsjooq.springdatajdbc;

import java.time.OffsetDateTime;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;

/**
 * Write-side aggregate for the {@code orders} table: the order row without its items. Because
 * saving an aggregate rewrites its children, the writable aggregate deliberately has none.
 * {@code @Version} gives optimistic locking: the UPDATE carries the version and fails if it
 * matches no row.
 *
 * @param id         order id, {@code null} before the first save
 * @param customerId owning customer id
 * @param status     order status
 * @param totalCents order total in cents
 * @param createdAt  creation time
 * @param version    optimistic locking version, {@code null} before the first save
 * @author Anupam
 */
@Table("orders")
public record OrderHeader(@Id Long id, Long customerId, String status, long totalCents,
                          OffsetDateTime createdAt, @Version Long version) {
}
