package com.anupam.springai10.dto;

/**
 * Request body of the chat endpoint.
 *
 * @param conversationId optional conversation ID; the server creates one if it is missing
 * @param message the customer message
 */
public record ChatRequest(String conversationId, String message) {
}
