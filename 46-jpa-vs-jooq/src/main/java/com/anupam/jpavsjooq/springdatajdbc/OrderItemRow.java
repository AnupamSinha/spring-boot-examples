package com.anupam.jpavsjooq.springdatajdbc;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/**
 * Child entity of {@link OrderWithItems}, stored in {@code order_items}.
 *
 * @param id             item id
 * @param sku            stock keeping unit
 * @param quantity       ordered quantity
 * @param unitPriceCents price per unit in cents
 * @author Anupam
 */
@Table("order_items")
public record OrderItemRow(@Id Long id, String sku, int quantity, long unitPriceCents) {
}
