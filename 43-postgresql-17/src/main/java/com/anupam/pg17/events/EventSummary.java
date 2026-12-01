package com.anupam.pg17.events;

/**
 * Top-level fields of an event, extracted with {@code JSON_TABLE}.
 *
 * @param eventId    id of the event row
 * @param event      event name
 * @param customerId customer id, or null when absent
 * @param tier       customer tier, or null
 * @param country    customer country, or null
 * @param payMethod  payment method, or null
 * @param payStatus  payment status, or null
 * @param coupon     coupon code, {@code NONE} when the event has none ({@code DEFAULT ... ON EMPTY})
 */
public record EventSummary(long eventId, String event, Long customerId, String tier, String country,
                           String payMethod, String payStatus, String coupon) {
}
