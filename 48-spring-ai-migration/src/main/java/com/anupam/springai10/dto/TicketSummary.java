package com.anupam.springai10.dto;

import java.util.List;

/**
 * Structured result of summarising a customer message.
 *
 * <p>{@code ChatClient.call().entity(TicketSummary.class)} adds format instructions derived from this
 * record to the prompt and deserialises the model reply into it.
 *
 * @param category short category such as {@code SHIPPING} or {@code REFUND}
 * @param urgency one of {@code LOW}, {@code MEDIUM} or {@code HIGH}
 * @param summary one sentence summary
 * @param suggestedActions follow-up actions for the support agent
 */
public record TicketSummary(String category, String urgency, String summary, List<String> suggestedActions) {
}
