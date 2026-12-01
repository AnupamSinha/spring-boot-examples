package com.anupam.springai10.dto;

/**
 * The chat options the active {@code ChatModel} will use by default.
 *
 * <p>Useful to confirm that {@code spring.ai.openai.chat.options.*} was bound and not silently ignored.
 *
 * @param model the default model name
 * @param temperature the default temperature, may be null
 */
public record ModelInfo(String model, Double temperature) {
}
