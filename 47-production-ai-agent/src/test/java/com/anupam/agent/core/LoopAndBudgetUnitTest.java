package com.anupam.agent.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.agent.config.AgentProperties;
import com.anupam.agent.core.LoopDetector.Verdict;
import com.anupam.agent.support.TestProps;
import org.junit.jupiter.api.Test;

/** Unit tests for the loop detector and the request budget. */
class LoopAndBudgetUnitTest {

    @Test
    void loopDetectorAllowsOneRepeatThenIntervenesThenStops() {
        LoopDetector detector = new LoopDetector(1);

        assertThat(detector.check("t", "{\"a\":1}")).isEqualTo(Verdict.ALLOW);
        assertThat(detector.check("t", "{\"a\":1}")).isEqualTo(Verdict.ALLOW);
        assertThat(detector.check("t", "{\"a\":1}")).isEqualTo(Verdict.INTERVENE);
        assertThat(detector.check("t", "{\"a\":1}")).isEqualTo(Verdict.STOP);
    }

    @Test
    void loopDetectorIgnoresKeyOrderAndWhitespace() {
        LoopDetector detector = new LoopDetector(0);

        assertThat(detector.check("t", "{\"a\":1,\"b\":[1,2]}")).isEqualTo(Verdict.ALLOW);
        assertThat(detector.check("t", "{ \"b\": [1, 2],\n \"a\": 1 }")).isEqualTo(Verdict.INTERVENE);
    }

    @Test
    void differentArgumentsOrToolsAreNotRepeats() {
        LoopDetector detector = new LoopDetector(0);

        assertThat(detector.check("t", "{\"a\":1}")).isEqualTo(Verdict.ALLOW);
        assertThat(detector.check("t", "{\"a\":2}")).isEqualTo(Verdict.ALLOW);
        assertThat(detector.check("u", "{\"a\":1}")).isEqualTo(Verdict.ALLOW);
    }

    @Test
    void loopDetectorHandlesNonJsonArguments() {
        LoopDetector detector = new LoopDetector(0);

        assertThat(detector.check("t", "not json")).isEqualTo(Verdict.ALLOW);
        assertThat(detector.check("t", "not json")).isEqualTo(Verdict.INTERVENE);
        assertThat(detector.check("t", null)).isEqualTo(Verdict.ALLOW);
    }

    @Test
    void budgetComputesCostFromPricesAndStopsAtEitherLimit() {
        AgentProperties.Pricing pricing = new AgentProperties.Pricing(2.50, 10.00);
        RequestBudget budget = new RequestBudget(0.50, 50_000, pricing);

        double cost = budget.record(100_000, 10_000);   // 0.25 + 0.10

        assertThat(cost).isCloseTo(0.35, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(budget.exceeded()).isFalse();
        budget.record(60_000, 0);                       // 0.15 more, 170,000 tokens total
        assertThat(budget.costUsd()).isCloseTo(0.50, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(budget.exceeded()).isTrue();
    }

    @Test
    void budgetStopsOnTokensEvenWhenCostIsLow() {
        RequestBudget budget = new RequestBudget(100.0, 1_000, TestProps.defaults().pricing());

        budget.record(600, 400);

        assertThat(budget.totalTokens()).isEqualTo(1_000);
        assertThat(budget.exceeded()).isTrue();
    }
}
