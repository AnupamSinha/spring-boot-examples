package com.anupam.agent.web;

import jakarta.validation.constraints.NotBlank;

/**
 * Body of a chat request. Length and content are checked by the input guardrail, which reports a
 * clean 422; the size of the HTTP body itself should be capped at the gateway.
 *
 * @param message        the user's message
 * @param conversationId existing conversation to continue, or null to start a new one
 */
public record ChatRequest(@NotBlank String message, String conversationId) {
}
