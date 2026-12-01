package com.anupam.webhook.admin;

import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Dead-letter replay and attempt history. Add admin authorization before exposing it. */
@RestController
@RequestMapping("/admin/webhooks")
public class WebhookReplayController {

    private final JdbcClient jdbc;

    /** Creates the controller. */
    public WebhookReplayController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Puts one dead-lettered delivery back to PENDING with a fresh attempt budget. */
    @PostMapping("/deliveries/{id}/replay")
    public ResponseEntity<Void> replayOne(@PathVariable long id) {
        int updated = jdbc.sql("""
                UPDATE webhook_deliveries
                SET status = 'PENDING', attempt_count = 0, next_attempt_at = NOW(), last_error = NULL
                WHERE id = :id AND status = 'DEAD_LETTER'
                """)
            .param("id", id)
            .update();
        return updated == 1 ? ResponseEntity.accepted().build() : ResponseEntity.notFound().build();
    }

    /**
     * Replays a subscription's dead letters from the last {@code daysBack} days, spreading
     * {@code next_attempt_at} so a recovering consumer receives about {@code perSecond} per second.
     */
    @PostMapping("/subscriptions/{subscriptionId}/replay")
    public Map<String, Integer> replayDeadLetters(
            @PathVariable long subscriptionId,
            @RequestParam(defaultValue = "7") int daysBack,
            @RequestParam(defaultValue = "10") int perSecond) {
        if (daysBack < 1 || perSecond < 1) {
            throw new IllegalArgumentException("daysBack and perSecond must be at least 1");
        }
        int updated = jdbc.sql("""
                UPDATE webhook_deliveries d
                SET status = 'PENDING', attempt_count = 0, last_error = NULL,
                    next_attempt_at = NOW()
                        + (r.n / CAST(:perSecond AS double precision)) * INTERVAL '1 second'
                FROM (
                    SELECT id, ROW_NUMBER() OVER (ORDER BY id) AS n
                    FROM webhook_deliveries
                    WHERE subscription_id = :subscriptionId
                      AND status = 'DEAD_LETTER'
                      AND created_at > NOW() - :daysBack * INTERVAL '1 day'
                ) r
                WHERE d.id = r.id AND d.status = 'DEAD_LETTER'
                """)
            .param("subscriptionId", subscriptionId)
            .param("daysBack", daysBack)
            .param("perSecond", perSecond)
            .update();
        return Map.of("replayed", updated);
    }

    /** Attempt history for one delivery, oldest first. */
    @GetMapping("/deliveries/{id}/attempts")
    public List<Map<String, Object>> attempts(@PathVariable long id) {
        return jdbc.sql("""
                SELECT attempt_no, started_at, duration_ms, response_code, error, response_snippet
                FROM webhook_delivery_attempts
                WHERE delivery_id = :id
                ORDER BY id
                """)
            .param("id", id)
            .query()
            .listOfRows();
    }
}
