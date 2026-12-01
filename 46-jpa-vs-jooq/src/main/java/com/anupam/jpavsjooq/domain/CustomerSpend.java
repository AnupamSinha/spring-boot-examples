package com.anupam.jpavsjooq.domain;

/**
 * One row of the top-customers report.
 *
 * @param customerId      customer id
 * @param email           customer email
 * @param totalSpentCents sum of the customer's order totals in cents
 * @param orderCount      number of orders counted
 * @author Anupam
 */
public record CustomerSpend(long customerId, String email, long totalSpentCents, long orderCount) {
}
