package com.anupam.agent.llm;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

/**
 * A {@link CallAdvisor} that times every LLM round trip. It sits closest to the model so the
 * timer covers only the provider call.
 */
@Component
public class LlmMetricsAdvisor implements CallAdvisor {

    private final MeterRegistry registry;

    /** Creates the advisor. */
    public LlmMetricsAdvisor(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        Timer.Sample sample = Timer.start(registry);
        String outcome = "error";
        try {
            ChatClientResponse response = chain.nextCall(request);
            outcome = "success";
            return response;
        } finally {
            sample.stop(registry.timer("agent.llm.call.duration", "outcome", outcome));
        }
    }

    @Override
    public String getName() {
        return "llmMetricsAdvisor";
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 100;
    }
}
