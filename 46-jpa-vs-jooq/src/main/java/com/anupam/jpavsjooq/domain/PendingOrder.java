package com.anupam.jpavsjooq.domain;

/**
 * The page-shaped result of the N+1 walkthrough: an order, its customer's email and the number
 * of items. Producing it from entities touches two lazy associations per order.
 *
 * @param orderId       order id
 * @param customerEmail customer email
 * @param itemCount     number of items in the order
 * @author Anupam
 */
public record PendingOrder(long orderId, String customerEmail, long itemCount) {
}
