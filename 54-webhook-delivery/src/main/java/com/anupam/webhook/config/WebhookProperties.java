package com.anupam.webhook.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Tunable settings for the delivery worker and URL validation.
 *
 * @param allowInsecureTargets development flag: allow http and private addresses (never enable in production)
 * @param batchSize            rows claimed per worker tick
 * @param leaseSeconds         how long a claimed row stays IN_PROGRESS before the reaper recovers it
 * @param maxConcurrentPerEndpoint in-flight requests allowed per subscription
 * @param workerThreads        size of the delivery thread pool
 */
@ConfigurationProperties("webhook")
public record WebhookProperties(
        @DefaultValue("false") boolean allowInsecureTargets,
        @DefaultValue("50") int batchSize,
        @DefaultValue("120") int leaseSeconds,
        @DefaultValue("4") int maxConcurrentPerEndpoint,
        @DefaultValue("16") int workerThreads) {
}
