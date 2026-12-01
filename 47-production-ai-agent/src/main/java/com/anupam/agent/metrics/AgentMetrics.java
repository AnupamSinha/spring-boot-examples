package com.anupam.agent.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * Micrometer metrics for the agent. Every tag has a small fixed set of values. Conversation ids,
 * user ids and model-supplied tool names never become tag values: the model can invent tool
 * names, so unregistered names are reported as {@code unknown}.
 */
@Component
public class AgentMetrics {

    private final MeterRegistry registry;

    /** Creates the metrics facade. */
    public AgentMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /** Counts a finished request by outcome (the lower-cased status). */
    public void recordRequest(String outcome) {
        registry.counter("agent.requests", "outcome", outcome).increment();
    }

    /** Counts one agent loop iteration (one LLM call). */
    public void recordIteration() {
        registry.counter("agent.iterations").increment();
    }

    /** Times a tool call. {@code toolName} must be a registered tool name or {@code unknown}. */
    public void recordToolCall(String toolName, String outcome, long durationMs) {
        registry.timer("agent.tool.call.duration", "tool", toolName, "outcome", outcome)
                .record(Duration.ofMillis(durationMs));
    }

    /** Adds the estimated cost in USD. */
    public void recordCost(double usd) {
        registry.counter("agent.cost.usd").increment(usd);
    }

    /** Adds token usage; {@code type} is {@code input} or {@code output}. */
    public void recordTokens(String type, long tokens) {
        registry.counter("agent.tokens", "type", type).increment(tokens);
    }

    /** Times a whole request. */
    public void recordLatency(String outcome, long latencyMs) {
        registry.timer("agent.request.duration", "outcome", outcome).record(Duration.ofMillis(latencyMs));
    }

    /** Counts a guardrail action; {@code guardrail} is one of a small fixed set. */
    public void recordGuardrail(String guardrail) {
        registry.counter("agent.guardrail.triggered", "guardrail", guardrail).increment();
    }

    /** Counts one LLM retry. */
    public void recordLlmRetry() {
        registry.counter("agent.llm.retries").increment();
    }
}
