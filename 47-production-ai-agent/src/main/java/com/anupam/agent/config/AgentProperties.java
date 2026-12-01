package com.anupam.agent.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed, validated limits for the agent. A bad value fails at startup, not on the first request.
 *
 * @param maxIterations        maximum LLM calls per request (hard upper bound 25)
 * @param maxCostPerRequest    per-request budget in USD
 * @param maxTokensPerRequest  per-request budget in tokens (prompt plus completion)
 * @param maxInputLength       maximum user message length in characters
 * @param maxToolOutputChars   tool output is truncated to this length before the model sees it
 * @param maxRepeatedToolCalls identical tool calls allowed after the first before intervention
 * @param toolTimeout          per-tool execution timeout
 * @param pricing              token prices used for the cost estimate
 * @param memory               conversation memory settings
 * @param approval             approval gate settings
 * @param retry                LLM retry settings
 */
@ConfigurationProperties(prefix = "agent")
@Validated
public record AgentProperties(
        @Min(1) @Max(25) int maxIterations,
        @DecimalMin("0.0001") double maxCostPerRequest,
        @Min(1) int maxTokensPerRequest,
        @Min(1) int maxInputLength,
        @Min(100) int maxToolOutputChars,
        @Min(0) @Max(5) int maxRepeatedToolCalls,
        @NotNull Duration toolTimeout,
        @NotNull @Valid Pricing pricing,
        @NotNull @Valid Memory memory,
        @NotNull @Valid Approval approval,
        @NotNull @Valid Retry retry) {

    /**
     * Token prices in USD per one million tokens.
     *
     * @param inputPerMillion  price of prompt tokens
     * @param outputPerMillion price of completion tokens
     */
    public record Pricing(@DecimalMin("0.0") double inputPerMillion, @DecimalMin("0.0") double outputPerMillion) {
    }

    /**
     * Memory settings.
     *
     * @param maxMessages messages kept per conversation
     */
    public record Memory(@Min(2) int maxMessages) {
    }

    /**
     * Approval gate settings.
     *
     * @param ttl how long a pending action stays valid
     */
    public record Approval(@NotNull Duration ttl) {
    }

    /**
     * Retry settings for LLM calls.
     *
     * @param maxAttempts    total attempts including the first
     * @param initialBackoff delay before the second attempt
     * @param maxBackoff     upper bound for any single delay
     */
    public record Retry(@Min(1) @Max(10) int maxAttempts, @NotNull Duration initialBackoff,
                        @NotNull Duration maxBackoff) {
    }
}
