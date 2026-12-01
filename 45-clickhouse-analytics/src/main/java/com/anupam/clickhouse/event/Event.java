package com.anupam.clickhouse.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One analytics event, matching the columns of the {@code events} table.
 *
 * @param eventId    unique id of the event
 * @param eventType  kind of event, for example {@code purchase}
 * @param userId     non-negative user id (stored as UInt64)
 * @param sessionId  session identifier, may be empty
 * @param country    country code
 * @param device     device class
 * @param amount     monetary amount with at most two decimals (stored as Decimal(18, 2))
 * @param durationMs duration in milliseconds, not negative
 * @param eventTime  when the event happened (stored with second precision, in UTC)
 */
public record Event(
        UUID eventId,
        String eventType,
        long userId,
        String sessionId,
        String country,
        String device,
        BigDecimal amount,
        int durationMs,
        Instant eventTime) {
}
