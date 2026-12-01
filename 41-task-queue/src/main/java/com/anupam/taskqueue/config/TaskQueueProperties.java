package com.anupam.taskqueue.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Settings under the {@code task-queue} prefix.
 *
 * @param broker             {@code redis} or {@code memory}
 * @param keyPrefix          prefix of every Redis key
 * @param workersEnabled     whether this instance runs workers, the promoter and the reaper
 * @param concurrency        maximum tasks running at once
 * @param pollInterval       wait between claim attempts when nothing is ready
 * @param visibilityTimeout  lease length; must exceed the slowest handler
 * @param promoteInterval    how often delayed tasks are promoted
 * @param reapInterval       how often expired leases are reclaimed
 * @param shutdownTimeout    how long shutdown waits for running tasks
 * @param idempotencyTtl     how long an idempotency key suppresses duplicates
 * @param defaultMaxAttempts attempts when a submission does not say
 * @param retry              backoff settings
 * @author Anupam
 */
@ConfigurationProperties(prefix = "task-queue")
public record TaskQueueProperties(
        @DefaultValue("redis") String broker,
        @DefaultValue("{tq}") String keyPrefix,
        @DefaultValue("true") boolean workersEnabled,
        @DefaultValue("8") int concurrency,
        @DefaultValue("200ms") Duration pollInterval,
        @DefaultValue("60s") Duration visibilityTimeout,
        @DefaultValue("1s") Duration promoteInterval,
        @DefaultValue("5s") Duration reapInterval,
        @DefaultValue("30s") Duration shutdownTimeout,
        @DefaultValue("24h") Duration idempotencyTtl,
        @DefaultValue("3") int defaultMaxAttempts,
        @DefaultValue Retry retry) {

    /**
     * Backoff settings.
     *
     * @param baseDelay delay after the first failure
     * @param maxDelay  cap for any delay
     * @param jitter    fraction of the delay that may be randomly removed
     */
    public record Retry(
            @DefaultValue("1s") Duration baseDelay,
            @DefaultValue("5m") Duration maxDelay,
            @DefaultValue("0.2") double jitter) {
    }
}
