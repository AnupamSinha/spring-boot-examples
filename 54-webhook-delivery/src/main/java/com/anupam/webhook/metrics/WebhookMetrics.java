package com.anupam.webhook.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Micrometer metrics: delivery counters and timers, queue age and dead-letter gauges. */
@Component
public class WebhookMetrics {

    private final MeterRegistry registry;

    /** Registers the queue gauges. They query the database when scraped. */
    public WebhookMetrics(MeterRegistry registry, JdbcClient jdbc) {
        this.registry = registry;

        Gauge.builder("webhook.queue.oldest_pending_age_seconds", jdbc, c -> c.sql("""
                        SELECT COALESCE(EXTRACT(EPOCH FROM NOW() - MIN(next_attempt_at)), 0)::double precision
                        FROM webhook_deliveries
                        WHERE status = 'PENDING' AND next_attempt_at <= NOW()
                        """).query(Double.class).single())
                .register(registry);

        Gauge.builder("webhook.deadletter.count", jdbc, c -> c.sql("""
                        SELECT COUNT(*)::double precision FROM webhook_deliveries WHERE status = 'DEAD_LETTER'
                        """).query(Double.class).single())
                .register(registry);
    }

    /** Counts one attempt and records its duration. Tags are low-cardinality on purpose. */
    public void recordDelivery(String eventType, int statusCode, long durationMs) {
        String statusClass = statusCode == 0 ? "network_error" : (statusCode / 100) + "xx";
        registry.counter("webhook.deliveries", "event_type", eventType, "status_class", statusClass).increment();
        registry.timer("webhook.delivery.duration", "event_type", eventType)
                .record(Duration.ofMillis(durationMs));
    }

    /** Counts leases recovered by the reaper (a worker died mid-delivery). */
    public void recordReaped(int count) {
        registry.counter("webhook.leases.reaped").increment(count);
    }
}
