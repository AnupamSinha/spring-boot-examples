package com.anupam.agent.llm;

import com.anupam.agent.config.AgentProperties;
import com.anupam.agent.metrics.AgentMetrics;
import java.time.Duration;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;

/**
 * The single place the agent talks to the model. Retries transient failures with exponential
 * backoff and jitter, and gives up immediately on permanent ones.
 *
 * <p>Spring AI's default error handler maps every 4xx response to {@link NonTransientAiException},
 * including 429 (rate limited) and 408 (timeout). Those two are retryable, so they are
 * recognised here from the status code at the start of the exception message.
 */
@Component
public class ResilientLlm {

    private static final Logger log = LoggerFactory.getLogger(ResilientLlm.class);

    private final ChatClient chatClient;
    private final AgentProperties.Retry retry;
    private final Sleeper sleeper;
    private final RandomGenerator random;
    private final AgentMetrics metrics;

    /** Creates the gateway. */
    public ResilientLlm(ChatClient chatClient, AgentProperties properties, Sleeper sleeper,
                        RandomGenerator random, AgentMetrics metrics) {
        this.chatClient = chatClient;
        this.retry = properties.retry();
        this.sleeper = sleeper;
        this.random = random;
        this.metrics = metrics;
    }

    /**
     * Calls the model, retrying transient failures.
     *
     * @throws LlmUnavailableException when retries are exhausted or the error is permanent
     */
    public ChatResponse call(Prompt prompt) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= retry.maxAttempts(); attempt++) {
            try {
                ChatResponse response = chatClient.prompt(prompt).call().chatResponse();
                if (response == null || response.getResult() == null) {
                    throw new TransientAiException("Empty response from model");
                }
                return response;
            } catch (RuntimeException e) {
                last = e;
                if (!isTransient(e)) {
                    log.error("Non-transient LLM failure, not retrying: {}", e.toString());
                    throw new LlmUnavailableException("Non-transient LLM failure", false, e);
                }
                if (attempt == retry.maxAttempts()) {
                    break;
                }
                Duration delay = backoff(attempt);
                metrics.recordLlmRetry();
                log.warn("Transient LLM failure (attempt {}/{}), retrying in {} ms: {}",
                        attempt, retry.maxAttempts(), delay.toMillis(), e.toString());
                try {
                    sleeper.sleep(delay);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new LlmUnavailableException("Interrupted while waiting to retry", true, ie);
                }
            }
        }
        throw new LlmUnavailableException("LLM unavailable after " + retry.maxAttempts() + " attempts", true, last);
    }

    /**
     * Delay before the retry that follows the given failed attempt (1-based): exponential, capped,
     * with "equal jitter" (half fixed, half random) so recovering instances do not retry in step.
     */
    Duration backoff(int failedAttempt) {
        long baseMs = retry.initialBackoff().toMillis() << Math.min(failedAttempt - 1, 20);
        long cappedMs = Math.min(baseMs, retry.maxBackoff().toMillis());
        long half = cappedMs / 2;
        long jitter = half == 0 ? 0 : random.nextLong(half + 1);
        return Duration.ofMillis(half + jitter);
    }

    /** True for failures worth retrying: transient AI errors, network errors, 429 and 408. */
    public static boolean isTransient(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof TransientAiException || t instanceof ResourceAccessException) {
                return true;
            }
            if (t instanceof NonTransientAiException) {
                String message = t.getMessage();
                if (message != null && (message.startsWith("429") || message.startsWith("408"))) {
                    return true;
                }
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }
}
