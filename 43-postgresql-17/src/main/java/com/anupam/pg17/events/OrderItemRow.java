package com.anupam.pg17.events;

import java.math.BigDecimal;

/**
 * One line item produced by {@code JSON_TABLE} from an event's {@code items} array.
 *
 * @param eventId   id of the event row
 * @param lineNo    1-based position in the array ({@code FOR ORDINALITY})
 * @param sku       item SKU
 * @param qty       quantity
 * @param price     unit price
 * @param lineTotal {@code qty * price}
 */
public record OrderItemRow(long eventId, int lineNo, String sku, int qty, BigDecimal price,
                           BigDecimal lineTotal) {
}
