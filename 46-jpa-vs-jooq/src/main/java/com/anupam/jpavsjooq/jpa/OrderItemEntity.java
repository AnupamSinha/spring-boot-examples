package com.anupam.jpavsjooq.jpa;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * JPA mapping of the {@code order_items} table.
 *
 * @author Anupam
 */
@Entity
@Table(name = "order_items")
public class OrderItemEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private OrderEntity order;

    private String sku;

    private int quantity;

    private long unitPriceCents;

    /** Required by JPA. */
    protected OrderItemEntity() {
    }

    /**
     * Returns the id.
     *
     * @return the item id
     */
    public Long getId() {
        return id;
    }

    /**
     * Returns the stock keeping unit.
     *
     * @return the sku
     */
    public String getSku() {
        return sku;
    }

    /**
     * Returns the quantity.
     *
     * @return the ordered quantity
     */
    public int getQuantity() {
        return quantity;
    }

    /**
     * Returns the unit price.
     *
     * @return the price per unit in cents
     */
    public long getUnitPriceCents() {
        return unitPriceCents;
    }
}
