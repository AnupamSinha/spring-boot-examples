package com.anupam.agent.core;

import com.anupam.agent.config.AgentProperties;

/**
 * Token and cost budget for one request. Create one per request: a budget keyed by conversation
 * would keep growing and block every later request of a long conversation.
 */
public final class RequestBudget {

    private final double maxCostUsd;
    private final int maxTokens;
    private final AgentProperties.Pricing pricing;
    private long promptTokens;
    private long completionTokens;

    /** Creates a budget with the given limits and token prices. */
    public RequestBudget(double maxCostUsd, int maxTokens, AgentProperties.Pricing pricing) {
        this.maxCostUsd = maxCostUsd;
        this.maxTokens = maxTokens;
        this.pricing = pricing;
    }

    /**
     * Adds the usage of one LLM call.
     *
     * @return the cost of this call in USD
     */
    public double record(long prompt, long completion) {
        promptTokens += prompt;
        completionTokens += completion;
        return cost(prompt, completion);
    }

    /** True once either the cost or the token limit has been reached. */
    public boolean exceeded() {
        return costUsd() >= maxCostUsd || totalTokens() >= maxTokens;
    }

    /** Estimated cost so far in USD. */
    public double costUsd() {
        return cost(promptTokens, completionTokens);
    }

    /** Tokens used so far. */
    public int totalTokens() {
        return (int) Math.min(Integer.MAX_VALUE, promptTokens + completionTokens);
    }

    private double cost(long prompt, long completion) {
        return prompt / 1_000_000.0 * pricing.inputPerMillion()
                + completion / 1_000_000.0 * pricing.outputPerMillion();
    }
}
