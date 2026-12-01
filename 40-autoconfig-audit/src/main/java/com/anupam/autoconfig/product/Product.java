package com.anupam.autoconfig.product;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

/**
 * A product in the catalogue. Gives the example application a realistic JPA entity.
 *
 * @author Anupam
 */
@Entity
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private long priceCents;

    /** Required by JPA. */
    protected Product() {
    }

    /**
     * Creates a product.
     *
     * @param name       product name
     * @param priceCents price in cents
     */
    public Product(String name, long priceCents) {
        this.name = name;
        this.priceCents = priceCents;
    }

    /**
     * Returns the generated identifier.
     *
     * @return the id, or {@code null} if not yet persisted
     */
    public Long getId() {
        return id;
    }

    /**
     * Returns the product name.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the price in cents.
     *
     * @return the price in cents
     */
    public long getPriceCents() {
        return priceCents;
    }
}
