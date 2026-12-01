package com.anupam.webhook.delivery;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes old delivered rows and fanned-out outbox rows in small batches. */
@Component
@ConditionalOnProperty(name = "webhook.worker.enabled", havingValue = "true", matchIfMissing = true)
public class WebhookCleanup {

    private final JdbcClient jdbc;

    /** Creates the cleanup job. */
    public WebhookCleanup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Runs nightly. Attempt rows are removed by ON DELETE CASCADE. */
    @Scheduled(cron = "0 0 3 * * *")
    public void cleanupOldRows() {
        int deleted;
        do {
            deleted = jdbc.sql("""
                    DELETE FROM webhook_deliveries
                    WHERE id IN (
                        SELECT id FROM webhook_deliveries
                        WHERE status = 'DELIVERED' AND created_at < NOW() - INTERVAL '30 days'
                        LIMIT 5000
                    )
                    """).update();
        } while (deleted > 0);
        do {
            deleted = jdbc.sql("""
                    DELETE FROM outbox_events
                    WHERE id IN (
                        SELECT id FROM outbox_events
                        WHERE fanned_out_at IS NOT NULL AND fanned_out_at < NOW() - INTERVAL '30 days'
                        LIMIT 5000
                    )
                    """).update();
        } while (deleted > 0);
    }
}
