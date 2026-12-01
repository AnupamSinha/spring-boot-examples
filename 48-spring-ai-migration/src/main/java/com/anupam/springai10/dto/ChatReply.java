package com.anupam.springai10.dto;

/**
 * Response body of the chat endpoint.
 *
 * @param conversationId the conversation ID to send with the next message
 * @param answer the model answer
 */
public record ChatReply(String conversationId, String answer) {
}
