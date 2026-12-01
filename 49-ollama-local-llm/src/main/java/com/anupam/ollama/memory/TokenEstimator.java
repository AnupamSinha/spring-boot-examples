package com.anupam.ollama.memory;

import org.springframework.ai.chat.messages.Message;

/**
 * Estimates how many tokens a message uses. Real counts depend on the model's tokenizer, so any estimate
 * needs a safety margin.
 */
@FunctionalInterface
public interface TokenEstimator {

    /**
     * Estimates the tokens in a piece of text.
     *
     * @param text the text, may be null
     * @return the estimated token count, never negative
     */
    int estimate(String text);

    /**
     * Estimates the tokens of a message, including a small allowance for role markers.
     *
     * @param message the message
     * @return the estimated token count
     */
    default int estimate(Message message) {
        return estimate(message.getText()) + 4;
    }

    /**
     * A rough estimator that assumes about four characters per token, a common rule of thumb for English text.
     * It is a heuristic, not a tokenizer.
     *
     * @return the estimator
     */
    static TokenEstimator charsPerToken() {
        return text -> text == null ? 0 : (text.length() + 3) / 4;
    }
}
