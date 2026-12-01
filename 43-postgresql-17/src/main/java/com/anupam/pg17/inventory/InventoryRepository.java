package com.anupam.pg17.inventory;

import java.util.List;

/**
 * Persistence for {@code product_inventory}.
 */
public interface InventoryRepository {

    /**
     * Merges the lines into the inventory in a single {@code MERGE ... RETURNING} statement.
     * The lines must have distinct SKUs, because MERGE rejects a target row that is affected twice.
     *
     * @param lines      shipment lines with distinct SKUs
     * @param pruneEmpty whether to delete rows with quantity 0 that are not in the shipment
     * @return one row per inserted, updated or deleted inventory row
     */
    List<MergeRow> mergeShipment(List<ShipmentLine> lines, boolean pruneEmpty);

    /**
     * Lists the whole inventory.
     *
     * @return all rows ordered by SKU
     */
    List<InventoryItem> findAll();
}
