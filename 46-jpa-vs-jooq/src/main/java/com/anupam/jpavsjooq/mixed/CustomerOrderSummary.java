package com.anupam.jpavsjooq.mixed;

/**
 * Result of {@link MixedOrderService#placeOrderAndSummarize}: the new order's id and the
 * customer's totals as seen by a jOOQ query in the same transaction.
 *
 * @param orderId    id of the order written with JPA
 * @param orderCount number of orders the customer has, per jOOQ
 * @param totalCents sum of the customer's order totals in cents, per jOOQ
 * @author Anupam
 */
public record CustomerOrderSummary(long orderId, long orderCount, long totalCents) {
}
