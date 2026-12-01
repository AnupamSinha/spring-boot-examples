package com.anupam.pg17.inventory;

/**
 * One row returned by {@code MERGE ... RETURNING}.
 *
 * @param action   value of {@code merge_action()}: INSERT, UPDATE or DELETE
 * @param sku      stock keeping unit
 * @param name     product name after the action (before it for DELETE)
 * @param quantity quantity after the action (before it for DELETE)
 */
public record MergeRow(String action, String sku, String name, int quantity) {
}
