package com.anupam.webhook.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Expands each outbox event into one delivery row per active subscriber. */
@Component
@ConditionalOnProperty(name = "webhook.worker.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxFanout {

    private final JdbcClient jdbc;

    /** Creates the fan-out job. */
    public OutboxFanout(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Fans out up to 200 events in one short, database-only transaction. SKIP LOCKED lets several
     * instances run side by side, and ON CONFLICT makes a repeat harmless.
     */
    @Scheduled(fixedDelay = 500)
    @Transactional
    public void fanOut() {
        jdbc.sql("""
                WITH claimed AS (
                    SELECT id FROM outbox_events
                    WHERE fanned_out_at IS NULL
                    ORDER BY id
                    LIMIT 200
                    FOR UPDATE SKIP LOCKED
                ),
                inserted AS (
                    INSERT INTO webhook_deliveries
                        (event_id, subscription_id, event_type, aggregate_id, payload)
                    SELECT e.event_id, s.id, e.event_type, e.aggregate_id, e.payload
                    FROM outbox_events e
                    JOIN claimed c ON c.id = e.id
                    JOIN webhook_subscriptions s
                      ON s.event_type = e.event_type AND s.active
                    ON CONFLICT (event_id, subscription_id) DO NOTHING
                )
                UPDATE outbox_events SET fanned_out_at = NOW()
                WHERE id IN (SELECT id FROM claimed)
                """)
            .update();
    }
}
