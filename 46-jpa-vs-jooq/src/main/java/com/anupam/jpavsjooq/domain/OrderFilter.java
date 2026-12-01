package com.anupam.jpavsjooq.domain;

import java.time.OffsetDateTime;

/**
 * Optional search criteria. A {@code null} component means "do not filter on this".
 *
 * @param status      exact status match
 * @param customerId  exact customer match
 * @param createdFrom inclusive lower bound on the creation time
 * @author Anupam
 */
public record OrderFilter(String status, Long customerId, OffsetDateTime createdFrom) {

    /**
     * Returns a filter that matches every order.
     *
     * @return an empty filter
     */
    public static OrderFilter none() {
        return new OrderFilter(null, null, null);
    }
}
