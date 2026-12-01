package com.anupam.webhook.delivery;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Records delivery outcomes, each in its own short transaction. */
@Repository
public class WebhookResultRepository {

    private static final int CIRCUIT_THRESHOLD = 10;
    private static final int CIRCUIT_COOLDOWN_SECONDS = 300;

    private final JdbcClient jdbc;
    private final RetrySchedule schedule;

    /** Creates the repository. */
    public WebhookResultRepository(JdbcClient jdbc, RetrySchedule schedule) {
        this.jdbc = jdbc;
        this.schedule = schedule;
    }

    /**
     * Writes the attempt log row, updates the delivery and updates the circuit state in one transaction.
     * The delivery update only applies while the row is still IN_PROGRESS, so a stale worker cannot
     * overwrite a row the reaper already reset.
     */
    @Transactional
    public Outcome record(ClaimedDelivery d, DeliveryResult r) {
        Outcome outcome = ResponseClassifier.classify(r, d.attemptCount(), d.maxAttempts());
        long delaySeconds = outcome == Outcome.RETRY
                ? schedule.delaySeconds(d.attemptCount(), r.retryAfterSeconds()) : 0;

        jdbc.sql("""
                INSERT INTO webhook_delivery_attempts
                    (delivery_id, attempt_no, duration_ms, response_code, error, response_snippet)
                VALUES (:id, :attemptNo, :durationMs, :code, :error, :snippet)
                """)
            .param("id", d.id())
            .param("attemptNo", d.attemptCount())
            .param("durationMs", (int) r.durationMs())
            .param("code", r.statusCode())
            .param("error", r.error())
            .param("snippet", r.responseSnippet())
            .update();

        jdbc.sql("""
                UPDATE webhook_deliveries
                SET status = CAST(:status AS text),
                    last_response_code = :code,
                    last_error = :error,
                    next_attempt_at = NOW() + :delay * INTERVAL '1 second',
                    delivered_at = CASE WHEN CAST(:status AS text) = 'DELIVERED' THEN NOW() END,
                    lease_expires_at = NULL
                WHERE id = :id AND status = 'IN_PROGRESS'
                """)
            .param("status", outcome == Outcome.RETRY ? "PENDING" : outcome.name())
            .param("code", r.statusCode())
            .param("error", r.error())
            .param("delay", delaySeconds)
            .param("id", d.id())
            .update();

        updateCircuit(d.subscriptionId(), r.statusCode());
        return outcome;
    }

    /** Puts a claimed row back without counting the attempt. */
    @Transactional
    public void giveBack(ClaimedDelivery d, int delaySeconds) {
        jdbc.sql("""
                UPDATE webhook_deliveries
                SET status = 'PENDING',
                    attempt_count = attempt_count - 1,
                    next_attempt_at = NOW() + :delay * INTERVAL '1 second',
                    lease_expires_at = NULL
                WHERE id = :id AND status = 'IN_PROGRESS'
                """)
            .param("delay", delaySeconds)
            .param("id", d.id())
            .update();
    }

    private void updateCircuit(long subscriptionId, int status) {
        if (ResponseClassifier.isSuccess(status)) {
            jdbc.sql("""
                    UPDATE webhook_subscriptions
                    SET consecutive_failures = 0, circuit_open_until = NULL
                    WHERE id = :id
                    """).param("id", subscriptionId).update();
        } else if (ResponseClassifier.isRetryable(status)) {
            jdbc.sql("""
                    UPDATE webhook_subscriptions
                    SET consecutive_failures = consecutive_failures + 1,
                        circuit_open_until = CASE
                            WHEN consecutive_failures + 1 >= :threshold
                            THEN NOW() + :cooldown * INTERVAL '1 second'
                            ELSE circuit_open_until END
                    WHERE id = :id
                    """)
                .param("threshold", CIRCUIT_THRESHOLD)
                .param("cooldown", CIRCUIT_COOLDOWN_SECONDS)
                .param("id", subscriptionId)
                .update();
        }
    }
}
