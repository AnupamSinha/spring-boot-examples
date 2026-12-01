package com.anupam.pg17.inventory;

import java.util.List;

/**
 * Request body of {@code POST /api/inventory/shipments}.
 *
 * @param lines      shipment lines
 * @param pruneEmpty when true, inventory rows that are not part of the shipment and have quantity 0
 *                   are deleted ({@code WHEN NOT MATCHED BY SOURCE})
 */
public record ShipmentRequest(List<ShipmentLine> lines, boolean pruneEmpty) {
}
