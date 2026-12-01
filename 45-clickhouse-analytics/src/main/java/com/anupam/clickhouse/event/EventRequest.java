package com.anupam.clickhouse.event;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * JSON body of {@code POST /api/events}. Optional fields get defaults in {@link #toEvent(Clock)}.
 *
 * @param eventId    optional; a random UUID is generated when absent
 * @param eventType  required, letters, digits, dot, underscore or dash
 * @param userId     required, not negative
 * @param sessionId  optional
 * @param country    required, two upper-case letters
 * @param device     required, letters, digits, dot, underscore or dash
 * @param amount     optional, not negative, at most two decimals; defaults to zero
 * @param durationMs optional, not negative; defaults to zero
 * @param eventTime  optional ISO-8601 instant; defaults to the current time
 */
public record EventRequest(
        UUID eventId,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_.-]{1,64}") String eventType,
        @PositiveOrZero long userId,
        @Size(max = 128) String sessionId,
        @NotBlank @Pattern(regexp = "[A-Z]{2}") String country,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_.-]{1,32}") String device,
        @DecimalMin("0") @Digits(integer = 16, fraction = 2) BigDecimal amount,
        @PositiveOrZero Integer durationMs,
        Instant eventTime) {

    /** Converts the request to a domain event, filling in defaults. */
    public Event toEvent(Clock clock) {
        return new Event(
                eventId == null ? UUID.randomUUID() : eventId,
                eventType,
                userId,
                sessionId == null ? "" : sessionId,
                country,
                device,
                amount == null ? BigDecimal.ZERO : amount,
                durationMs == null ? 0 : durationMs,
                eventTime == null ? clock.instant() : eventTime);
    }
}
