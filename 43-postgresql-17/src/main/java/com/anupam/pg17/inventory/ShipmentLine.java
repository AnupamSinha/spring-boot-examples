package com.anupam.pg17.inventory;

/**
 * One line of a shipment: a SKU, its display name and the quantity received.
 *
 * @param sku      stock keeping unit
 * @param name     product name
 * @param quantity units received, at least 1
 */
public record ShipmentLine(String sku, String name, int quantity) {
}
