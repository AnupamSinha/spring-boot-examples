package com.anupam.agent.guardrails;

/**
 * Outcome of an input check.
 *
 * @param passed    true when the input may proceed
 * @param reason    message safe to show the caller, null when passed
 * @param guardrail short fixed name of the rule that fired, null when passed (used as a metric tag)
 */
public record GuardrailResult(boolean passed, String reason, String guardrail) {

    /** A passing result. */
    public static GuardrailResult ok() {
        return new GuardrailResult(true, null, null);
    }

    /** A failing result. */
    public static GuardrailResult blocked(String guardrail, String reason) {
        return new GuardrailResult(false, reason, guardrail);
    }
}
