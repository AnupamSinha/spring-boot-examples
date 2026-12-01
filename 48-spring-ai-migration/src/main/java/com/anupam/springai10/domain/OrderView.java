package com.anupam.springai10.domain;

/**
 * Small view of an order that is safe to send to a model.
 *
 * <p>Tool results are serialized to JSON and sent to the model provider, so this record carries only
 * the fields the model needs and is not a persistence entity.
 *
 * @param orderId the order ID, for example {@code ORD-1042}
 * @param status the fulfilment status
 * @param totalCents the order total in cents
 * @param customerEmail the customer email
 */
public record OrderView(String orderId, String status, long totalCents, String customerEmail) {
}
