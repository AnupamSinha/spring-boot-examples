package com.anupam.pg17.inventory;

import java.time.Instant;

/**
 * A row of {@code product_inventory}.
 *
 * @param sku       stock keeping unit
 * @param name      product name
 * @param quantity  units in stock
 * @param updatedAt last change time
 */
public record InventoryItem(String sku, String name, int quantity, Instant updatedAt) {
}
