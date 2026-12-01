package com.anupam.agent.approval;

import java.time.Instant;
import java.util.List;

/**
 * A state-changing tool call waiting for a human decision.
 *
 * @param id             id the client sends back to approve or decline
 * @param conversationId conversation the call belongs to
 * @param userId         the only user allowed to decide
 * @param toolCallId     provider id of the model's tool call
 * @param toolName       tool the model wants to run
 * @param arguments      raw JSON arguments proposed by the model
 * @param turn           messages of the paused turn, starting with the user message
 * @param expiresAt      time after which the action can no longer be approved
 */
public record PendingAction(String id, String conversationId, String userId, String toolCallId, String toolName,
                            String arguments, List<StoredMessage> turn, Instant expiresAt) {
}
