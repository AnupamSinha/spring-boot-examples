package com.anupam.jpavsjooq.domain;

/**
 * Read model of one order item.
 *
 * @param id             item id
 * @param sku            stock keeping unit
 * @param quantity       ordered quantity
 * @param unitPriceCents price per unit in cents
 * @author Anupam
 */
public record OrderItemView(long id, String sku, int quantity, long unitPriceCents) {
}
