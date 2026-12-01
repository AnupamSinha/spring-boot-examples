package com.anupam.redisstreams.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Settings under {@code app.redis.stream}.
 *
 * @param key               stream key
 * @param deadLetterKey     dead-letter stream key
 * @param group             consumer group name
 * @param consumer          consumer name, unique per running instance
 * @param maxStreamLength   approximate MAXLEN applied on every XADD
 * @param batchSize         entries per read
 * @param pollTimeout       how long a read blocks
 * @param maxAttempts       total deliveries before dead-lettering
 * @param claimMinIdle      idle time before a pending entry may be claimed
 * @param recoveryInterval  delay between recovery passes
 * @param recoveryBatchSize entries claimed per pass
 * @author Anupam
 */
@ConfigurationProperties("app.redis.stream")
public record StreamProperties(
        @DefaultValue("orders-stream") String key,
        @DefaultValue("orders-stream.DLQ") String deadLetterKey,
        @DefaultValue("order-consumers") String group,
        @DefaultValue("consumer-1") String consumer,
        @DefaultValue("100000") long maxStreamLength,
        @DefaultValue("10") int batchSize,
        @DefaultValue("100ms") Duration pollTimeout,
        @DefaultValue("3") int maxAttempts,
        @DefaultValue("30s") Duration claimMinIdle,
        @DefaultValue("15s") Duration recoveryInterval,
        @DefaultValue("50") int recoveryBatchSize) {
}
