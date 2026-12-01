package com.anupam.replication.orders;

import java.util.Optional;

/**
 * Persistence of orders. Which database a call reaches is decided by the routing DataSource, not by the
 * caller: writes inside the write gate go to the permitted database, reads go to the active one.
 */
public interface OrderStore {

    /**
     * Inserts an order.
     *
     * @param userId     the ordering user
     * @param totalCents the order total in cents
     * @return the generated id
     */
    long insert(long userId, long totalCents);

    /**
     * Finds an order.
     *
     * @param id the order id
     * @return the order, or empty
     */
    Optional<Order> find(long id);

    /**
     * Counts all orders.
     *
     * @return the number of rows
     */
    long count();
}
