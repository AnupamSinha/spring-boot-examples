package com.anupam.agent.core;

import static com.anupam.agent.support.ScriptedChatModel.text;
import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.agent.support.AgentIntegrationTest;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.web.client.ResourceAccessException;

/** Retry with backoff on transient LLM errors, and the fallback response. */
class RetryAndFallbackTest extends AgentIntegrationTest {

    @org.springframework.beans.factory.annotation.Autowired
    private io.micrometer.core.instrument.MeterRegistry meters;

    @Test
    void transientFailuresAreRetriedWithGrowingBackoffThenSucceed() {
        model.then(new TransientAiException("503 - overloaded"))
                .then(new ResourceAccessException("read timed out"))
                .then(text("Here is your answer."));

        AgentResponse response = chat("alice", "Hello");

        assertThat(response.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(model.calls()).isEqualTo(3);
        List<Duration> delays = sleeper.delays();
        assertThat(delays).hasSize(2);
        // initial backoff 100 ms, equal jitter: first delay 50-100 ms, second 100-200 ms
        assertThat(delays.get(0).toMillis()).isBetween(50L, 100L);
        assertThat(delays.get(1).toMillis()).isBetween(100L, 200L);
    }

    @Test
    void whenRetriesAreExhaustedTheAgentReturnsAFallbackNotAnException() {
        model.then(new TransientAiException("503 - down"))
                .then(new TransientAiException("503 - down"))
                .then(new TransientAiException("503 - down"));

        AgentResponse response = chat("alice", "Hello");

        assertThat(response.status()).isEqualTo(AgentStatus.UNAVAILABLE);
        assertThat(response.message()).isEqualTo(AgentOrchestrator.FALLBACK_MESSAGE).doesNotContain("503");
        assertThat(model.calls()).isEqualTo(3);
        assertThat(sleeper.delays()).hasSize(2);
    }

    @Test
    void permanentErrorsAreNotRetried() {
        model.then(new NonTransientAiException("400 - invalid request"));

        AgentResponse response = chat("alice", "Hello");

        assertThat(response.status()).isEqualTo(AgentStatus.UNAVAILABLE);
        assertThat(model.calls()).isEqualTo(1);
        assertThat(sleeper.delays()).isEmpty();
    }

    @Test
    void rateLimitingIsRetriedEvenThoughSpringAiClassifiesItAsNonTransient() {
        model.then(new NonTransientAiException("429 - rate limited")).then(text("ok"));

        AgentResponse response = chat("alice", "Hello");

        assertThat(response.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(model.calls()).isEqualTo(2);
    }

    @Test
    void retriesAreCountedInMetrics() {
        double before = meters.counter("agent.llm.retries").count();
        model.then(new TransientAiException("503")).then(text("ok"));

        chat("alice", "Hello");

        assertThat(sleeper.delays()).hasSize(1);
        assertThat(meters.counter("agent.llm.retries").count() - before).isEqualTo(1.0);
    }
}
