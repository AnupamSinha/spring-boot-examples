package com.anupam.webhook.delivery;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Claims due deliveries with FOR UPDATE SKIP LOCKED and recovers expired leases. */
@Repository
public class WebhookClaimRepository {

    private final JdbcClient jdbc;

    /** Creates the repository. */
    public WebhookClaimRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Claims up to {@code batchSize} due rows in one auto-committed statement: marks them IN_PROGRESS,
     * increments the attempt count and sets a lease. Concurrent callers receive disjoint rows.
     * Deliberately not {@code @Transactional}: nothing stays open after the statement.
     */
    public List<ClaimedDelivery> claimBatch(int batchSize, int leaseSeconds) {
        return jdbc.sql("""
                UPDATE webhook_deliveries d
                SET status = 'IN_PROGRESS',
                    attempt_count = d.attempt_count + 1,
                    lease_expires_at = NOW() + :leaseSeconds * INTERVAL '1 second'
                FROM webhook_subscriptions s
                WHERE s.id = d.subscription_id
                  AND d.id IN (
                      SELECT d2.id
                      FROM webhook_deliveries d2
                      JOIN webhook_subscriptions s2 ON s2.id = d2.subscription_id
                      WHERE d2.status = 'PENDING'
                        AND d2.next_attempt_at <= NOW()
                        AND s2.active
                        AND (s2.circuit_open_until IS NULL OR s2.circuit_open_until <= NOW())
                      ORDER BY d2.next_attempt_at
                      LIMIT :batchSize
                      FOR UPDATE OF d2 SKIP LOCKED
                  )
                RETURNING d.id, d.subscription_id, d.event_id, d.event_type, d.aggregate_id,
                          d.payload::text AS payload, d.attempt_count, d.max_attempts,
                          s.target_url, s.api_version, s.rate_limit_per_sec, s.secret,
                          CASE WHEN s.previous_secret_expires_at > NOW()
                               THEN s.previous_secret END AS previous_secret
                """)
            .param("leaseSeconds", leaseSeconds)
            .param("batchSize", batchSize)
            .query(ClaimedDelivery.class)
            .list();
    }

    /** Returns rows whose worker died to PENDING, or dead-letters them if attempts are used up. */
    public int reapExpiredLeases() {
        return jdbc.sql("""
                UPDATE webhook_deliveries
                SET status = CASE WHEN attempt_count >= max_attempts
                                  THEN 'DEAD_LETTER' ELSE 'PENDING' END,
                    last_error = 'Worker lease expired',
                    next_attempt_at = NOW(),
                    lease_expires_at = NULL
                WHERE status = 'IN_PROGRESS' AND lease_expires_at < NOW()
                """)
            .update();
    }
}
