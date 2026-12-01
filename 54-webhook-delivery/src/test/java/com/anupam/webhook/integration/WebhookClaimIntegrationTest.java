package com.anupam.webhook.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.webhook.delivery.ClaimedDelivery;
import com.anupam.webhook.delivery.DeliveryResult;
import com.anupam.webhook.delivery.WebhookClaimRepository;
import com.anupam.webhook.delivery.WebhookResultRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the claim SQL against real PostgreSQL. Skipped automatically when Docker is unavailable.
 * The background worker is disabled so only the test claims rows.
 */
@SpringBootTest(properties = "webhook.worker.enabled=false")
@Testcontainers(disabledWithoutDocker = true)
class WebhookClaimIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired WebhookClaimRepository claims;
    @Autowired WebhookResultRepository results;
    @Autowired JdbcClient jdbc;

    private long subscriptionId;

    @BeforeEach
    void reset() {
        jdbc.sql("TRUNCATE webhook_delivery_attempts, webhook_deliveries, webhook_subscriptions, outbox_events "
                + "RESTART IDENTITY CASCADE").update();
        subscriptionId = jdbc.sql("""
                INSERT INTO webhook_subscriptions (event_type, target_url, secret)
                VALUES ('order.shipped', 'https://consumer.example.com/hook', 'whsec_test')
                RETURNING id
                """).query(Long.class).single();
    }

    private void seedPending(int count) {
        for (int i = 0; i < count; i++) {
            jdbc.sql("""
                    INSERT INTO webhook_deliveries (event_id, subscription_id, event_type, aggregate_id, payload)
                    VALUES (:e, :s, 'order.shipped', :a, CAST('{"n":1}' AS jsonb))
                    """)
                .param("e", UUID.randomUUID()).param("s", subscriptionId).param("a", "agg-" + i).update();
        }
    }

    private String statusOf(long id) {
        return jdbc.sql("SELECT status FROM webhook_deliveries WHERE id = :id")
                .param("id", id).query(String.class).single();
    }

    @Test
    void twoConcurrentWorkersNeverClaimTheSameRow() throws Exception {
        int total = 300;
        seedPending(total);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<List<ClaimedDelivery>>> futures = new ArrayList<>();
        for (int worker = 0; worker < 2; worker++) {
            futures.add(pool.submit(() -> {
                start.await();
                List<ClaimedDelivery> mine = new ArrayList<>();
                List<ClaimedDelivery> batch;
                while (!(batch = claims.claimBatch(7, 60)).isEmpty()) {   // small batches force overlap
                    mine.addAll(batch);
                }
                return mine;
            }));
        }
        start.countDown();

        Set<Long> seen = new HashSet<>();
        int claimed = 0;
        for (Future<List<ClaimedDelivery>> f : futures) {
            for (ClaimedDelivery d : f.get()) {
                claimed++;
                assertThat(seen.add(d.id())).as("row claimed twice: " + d.id()).isTrue();
                assertThat(d.attemptCount()).isEqualTo(1);
                assertThat(d.targetUrl()).isEqualTo("https://consumer.example.com/hook");
            }
        }
        pool.shutdown();
        assertThat(claimed).isEqualTo(total);
        assertThat(seen).hasSize(total);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM webhook_deliveries WHERE status = 'IN_PROGRESS'")
                .query(Long.class).single()).isEqualTo((long) total);
    }

    @Test
    void notYetDueRowsAndOpenCircuitsAreNotClaimed() {
        seedPending(2);
        jdbc.sql("UPDATE webhook_deliveries SET next_attempt_at = NOW() + INTERVAL '1 hour' WHERE id = 1").update();
        assertThat(claims.claimBatch(10, 60)).extracting(ClaimedDelivery::id).containsExactly(2L);

        jdbc.sql("UPDATE webhook_deliveries SET status = 'PENDING', next_attempt_at = NOW()").update();
        jdbc.sql("UPDATE webhook_subscriptions SET circuit_open_until = NOW() + INTERVAL '5 minutes'").update();
        assertThat(claims.claimBatch(10, 60)).isEmpty();
    }

    @Test
    void expiredLeaseReturnsToPendingOrDeadLettersWhenAttemptsUsedUp() {
        seedPending(2);
        claims.claimBatch(10, 60);
        jdbc.sql("UPDATE webhook_deliveries SET lease_expires_at = NOW() - INTERVAL '1 second'").update();
        jdbc.sql("UPDATE webhook_deliveries SET attempt_count = max_attempts WHERE id = 2").update();

        assertThat(claims.reapExpiredLeases()).isEqualTo(2);

        assertThat(statusOf(1)).isEqualTo("PENDING");
        assertThat(statusOf(2)).isEqualTo("DEAD_LETTER");
    }

    @Test
    void recordingResultsUpdatesDeliveryAttemptLogAndCircuit() {
        seedPending(1);
        ClaimedDelivery d = claims.claimBatch(1, 60).get(0);

        results.record(d, new DeliveryResult(503, null, null, "down", 12, false));
        assertThat(statusOf(d.id())).isEqualTo("PENDING");
        assertThat(jdbc.sql("SELECT consecutive_failures FROM webhook_subscriptions")
                .query(Integer.class).single()).isEqualTo(1);

        jdbc.sql("UPDATE webhook_deliveries SET next_attempt_at = NOW()").update();
        ClaimedDelivery second = claims.claimBatch(1, 60).get(0);
        assertThat(second.attemptCount()).isEqualTo(2);
        results.record(second, new DeliveryResult(200, null, null, "ok", 5, false));

        assertThat(statusOf(d.id())).isEqualTo("DELIVERED");
        assertThat(jdbc.sql("SELECT consecutive_failures FROM webhook_subscriptions")
                .query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT attempt_no FROM webhook_delivery_attempts ORDER BY id")
                .query(Integer.class).list()).containsExactly(1, 2);
    }

    @Test
    void tenConsecutiveFailuresOpenTheCircuit() {
        seedPending(1);
        for (int i = 0; i < 10; i++) {
            jdbc.sql("UPDATE webhook_deliveries SET status = 'PENDING', attempt_count = 0, next_attempt_at = NOW()")
                    .update();
            results.record(claims.claimBatch(1, 60).get(0), new DeliveryResult(500, null, null, null, 1, false));
        }
        assertThat(jdbc.sql("SELECT circuit_open_until > NOW() FROM webhook_subscriptions")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void giveBackDoesNotConsumeAnAttempt() {
        seedPending(1);
        ClaimedDelivery d = claims.claimBatch(1, 60).get(0);
        results.giveBack(d, 1);
        assertThat(jdbc.sql("SELECT attempt_count FROM webhook_deliveries").query(Integer.class).single()).isZero();
        assertThat(statusOf(d.id())).isEqualTo("PENDING");
    }
}
