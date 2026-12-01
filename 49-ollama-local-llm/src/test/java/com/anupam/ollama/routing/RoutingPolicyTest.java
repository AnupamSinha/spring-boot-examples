package com.anupam.ollama.routing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RoutingPolicyTest {

    private final RoutingPolicy policy = new RoutingPolicy(5, true);

    @Test
    void shortSimpleRequestGoesLocalWithCloudFallback() {
        RoutingDecision d = policy.decide("What is 2+2?", false, true);

        assertThat(d.primary()).isEqualTo(Route.LOCAL);
        assertThat(d.fallback()).isEqualTo(Route.CLOUD);
    }

    @Test
    void reasoningWordsAndLengthRaiseComplexityToTheCloud() {
        String message = "Explain " + "x".repeat(250);

        RoutingDecision d = policy.decide(message, false, true);

        assertThat(policy.complexity(message)).isEqualTo(250 / 100 + 3 + 0);
        assertThat(d.primary()).isEqualTo(Route.CLOUD);
        assertThat(d.fallback()).isEqualTo(Route.LOCAL);
    }

    @Test
    void sensitiveRequestsNeverFallBackToTheCloud() {
        RoutingDecision d = policy.decide("Explain " + "x".repeat(900), true, true);

        assertThat(d.primary()).isEqualTo(Route.LOCAL);
        assertThat(d.fallback()).isNull();
    }

    @Test
    void everythingStaysLocalWhenTheCloudIsNotAvailable() {
        RoutingDecision d = policy.decide("Explain " + "x".repeat(900), false, false);

        assertThat(d.primary()).isEqualTo(Route.LOCAL);
        assertThat(d.fallback()).isNull();
    }

    @Test
    void fallbackCanBeSwitchedOff() {
        RoutingDecision d = new RoutingPolicy(5, false).decide("hello", false, true);

        assertThat(d.primary()).isEqualTo(Route.LOCAL);
        assertThat(d.fallback()).isNull();
    }

    @Test
    void thresholdIsInclusive() {
        // 5 points: 2 from length plus 3 from "why"
        String message = "why" + "x".repeat(197);
        assertThat(policy.complexity(message)).isEqualTo(2 + 0);
        String withWord = "why " + "x".repeat(196);
        assertThat(policy.complexity(withWord)).isEqualTo(2 + 3);

        assertThat(policy.decide(withWord, false, true).primary()).isEqualTo(Route.CLOUD);
    }
}
