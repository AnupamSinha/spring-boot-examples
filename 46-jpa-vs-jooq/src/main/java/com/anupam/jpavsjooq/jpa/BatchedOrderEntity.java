package com.anupam.jpavsjooq.jpa;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/**
 * Same shape as {@link OrderEntity} but with a {@code SEQUENCE} id, so Hibernate can defer inserts
 * and send them in JDBC batches. {@code allocationSize} matches the increment of the database
 * sequence {@code orders_batched_seq} in {@code schema.sql}.
 *
 * @author Anupam
 */
@Entity
@Table(name = "orders_batched")
public class BatchedOrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "orders_batched_gen")
    @SequenceGenerator(name = "orders_batched_gen", sequenceName = "orders_batched_seq", allocationSize = 50)
    private Long id;

    private long customerId;

    private String status;

    private long totalCents;

    private OffsetDateTime createdAt;

    /** Required by JPA. */
    protected BatchedOrderEntity() {
    }

    /**
     * Creates a new row that is not yet persisted.
     *
     * @param customerId owning customer id
     * @param status     order status
     * @param totalCents order total in cents
     * @param createdAt  creation time
     */
    public BatchedOrderEntity(long customerId, String status, long totalCents, OffsetDateTime createdAt) {
        this.customerId = customerId;
        this.status = status;
        this.totalCents = totalCents;
        this.createdAt = createdAt;
    }

    /**
     * Returns the id.
     *
     * @return the generated id
     */
    public Long getId() {
        return id;
    }
}
