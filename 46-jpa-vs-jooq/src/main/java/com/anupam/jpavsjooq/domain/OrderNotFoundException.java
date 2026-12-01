package com.anupam.jpavsjooq.domain;

/**
 * Thrown when an operation targets an order that does not exist.
 *
 * @author Anupam
 */
public class OrderNotFoundException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param id the missing order id
     */
    public OrderNotFoundException(long id) {
        super("Order " + id + " not found");
    }
}
