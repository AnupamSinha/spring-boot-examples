package com.anupam.agent.core;

import java.time.Instant;

/**
 * Result of one agent request.
 *
 * @param status           how the request ended
 * @param message          answer text, or a short generic explanation for non-success statuses
 * @param conversationId   the conversation
 * @param requestId        id of this request, also written to the audit log
 * @param costUsd          estimated cost of this request in USD
 * @param totalTokens      tokens used by this request
 * @param iterations       LLM calls made
 * @param pendingApproval  set when {@code status} is APPROVAL_REQUIRED
 */
public record AgentResponse(AgentStatus status, String message, String conversationId, String requestId,
                            double costUsd, int totalTokens, int iterations, PendingApproval pendingApproval) {

    /**
     * An action the user must confirm.
     *
     * @param actionId  id to send to the approval endpoint
     * @param toolName  tool the model wants to run
     * @param arguments arguments the model proposed
     * @param expiresAt when the proposal expires
     */
    public record PendingApproval(String actionId, String toolName, String arguments, Instant expiresAt) {
    }
}
