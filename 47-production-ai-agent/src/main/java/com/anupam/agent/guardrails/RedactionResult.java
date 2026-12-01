package com.anupam.agent.guardrails;

/**
 * Result of redacting sensitive data from text.
 *
 * @param text  the text with sensitive values replaced
 * @param count number of values replaced
 */
public record RedactionResult(String text, int count) {

    /** True when at least one value was replaced. */
    public boolean redacted() {
        return count > 0;
    }
}
