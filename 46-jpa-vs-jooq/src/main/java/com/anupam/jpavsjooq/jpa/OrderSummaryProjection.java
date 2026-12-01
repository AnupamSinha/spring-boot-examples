package com.anupam.jpavsjooq.jpa;

/**
 * Closed interface projection: Spring Data selects only these three columns and builds no entity.
 *
 * @author Anupam
 */
public interface OrderSummaryProjection {

    /**
     * Returns the order id.
     *
     * @return the id
     */
    Long getId();

    /**
     * Returns the order status.
     *
     * @return the status
     */
    String getStatus();

    /**
     * Returns the order total.
     *
     * @return the total in cents
     */
    Long getTotalCents();
}
