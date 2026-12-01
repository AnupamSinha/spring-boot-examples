package com.anupam.agent.tool;

/**
 * Identity of the request a tool call belongs to.
 *
 * @param requestId      id generated per agent request
 * @param conversationId conversation the request belongs to
 * @param userId         authenticated user the tool must act for
 */
public record ToolCallContext(String requestId, String conversationId, String userId) {
}
