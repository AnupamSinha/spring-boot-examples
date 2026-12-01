package com.anupam.springai10.dto;

/**
 * Request body carrying one block of text, used by the summarise and policy endpoints.
 *
 * @param text the customer message or the policy question
 */
public record TextRequest(String text) {
}
