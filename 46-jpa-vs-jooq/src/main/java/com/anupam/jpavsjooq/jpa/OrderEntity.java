package com.anupam.jpavsjooq.jpa;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * JPA mapping of the {@code orders} table. Both associations are lazy, which is what makes the
 * N+1 walkthrough possible. The id uses {@code IDENTITY}, so Hibernate cannot batch inserts.
 *
 * @author Anupam
 */
@Entity
@Table(name = "orders")
public class OrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id")
    private CustomerEntity customer;

    private String status;

    private long totalCents;

    private OffsetDateTime createdAt;

    @Version
    private long version;

    @OneToMany(mappedBy = "order")
    @OrderBy("id")
    private List<OrderItemEntity> items = new ArrayList<>();

    /** Required by JPA. */
    protected OrderEntity() {
    }

    /**
     * Creates a new order that is not yet persisted.
     *
     * @param customer   owning customer (a reference is enough)
     * @param status     order status
     * @param totalCents order total in cents
     * @param createdAt  creation time
     */
    public OrderEntity(CustomerEntity customer, String status, long totalCents, OffsetDateTime createdAt) {
        this.customer = customer;
        this.status = status;
        this.totalCents = totalCents;
        this.createdAt = createdAt;
    }

    /**
     * Returns the id.
     *
     * @return the order id
     */
    public Long getId() {
        return id;
    }

    /**
     * Returns the owning customer (lazy).
     *
     * @return the customer proxy or entity
     */
    public CustomerEntity getCustomer() {
        return customer;
    }

    /**
     * Returns the status.
     *
     * @return the order status
     */
    public String getStatus() {
        return status;
    }

    /**
     * Changes the status. Hibernate writes the change at flush time (dirty checking).
     *
     * @param status the new status
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * Returns the total.
     *
     * @return the total in cents
     */
    public long getTotalCents() {
        return totalCents;
    }

    /**
     * Returns the creation time.
     *
     * @return the creation time
     */
    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * Returns the optimistic locking version.
     *
     * @return the current version
     */
    public long getVersion() {
        return version;
    }

    /**
     * Returns the items (lazy).
     *
     * @return the order items ordered by id
     */
    public List<OrderItemEntity> getItems() {
        return items;
    }
}
