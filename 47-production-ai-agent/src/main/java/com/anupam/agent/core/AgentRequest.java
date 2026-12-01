package com.anupam.agent.core;

/**
 * Input to the orchestrator.
 *
 * @param userId         authenticated user (taken from the security context, never from the body)
 * @param conversationId id of a conversation the user owns
 * @param message        the user's message
 */
public record AgentRequest(String userId, String conversationId, String message) {
}
