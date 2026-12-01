package com.anupam.redisstreams.model;

import java.math.BigDecimal;

/**
 * One line of an order.
 *
 * @param productId product identifier
 * @param name      display name
 * @param quantity  units ordered
 * @param price     unit price
 * @author Anupam
 */
public record OrderItem(String productId, String name, int quantity, BigDecimal price) {
}
