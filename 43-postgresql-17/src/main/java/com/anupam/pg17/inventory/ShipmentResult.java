package com.anupam.pg17.inventory;

import java.util.List;
import java.util.Map;

/**
 * Outcome of applying a shipment.
 *
 * @param rows          rows reported by {@code MERGE ... RETURNING}
 * @param countByAction number of returned rows per {@code merge_action()} value
 */
public record ShipmentResult(List<MergeRow> rows, Map<String, Long> countByAction) {
}
