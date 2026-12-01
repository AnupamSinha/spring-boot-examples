package com.anupam.webhook.delivery;

import com.anupam.webhook.config.WebhookProperties;
import com.anupam.webhook.metrics.WebhookMetrics;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Claims due deliveries, sends them in parallel with no transaction held, and records each result.
 * Disable with {@code webhook.worker.enabled=false}.
 */
@Component
@ConditionalOnProperty(name = "webhook.worker.enabled", havingValue = "true", matchIfMissing = true)
public class WebhookDeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryWorker.class);

    private final WebhookClaimRepository claims;
    private final WebhookResultRepository results;
    private final WebhookSender sender;
    private final WebhookMetrics metrics;
    private final WebhookProperties props;
    private final PerKeyRateLimiter rateLimiter;
    private final ConcurrentMap<Long, Semaphore> endpointPermits = new ConcurrentHashMap<>();
    private final ExecutorService executor;

    /** Creates the worker. */
    public WebhookDeliveryWorker(WebhookClaimRepository claims, WebhookResultRepository results,
                                 WebhookSender sender, WebhookMetrics metrics,
                                 WebhookProperties props, Clock clock) {
        this.claims = claims;
        this.results = results;
        this.sender = sender;
        this.metrics = metrics;
        this.props = props;
        this.rateLimiter = new PerKeyRateLimiter(() -> clock.instant().getEpochSecond());
        this.executor = Executors.newFixedThreadPool(props.workerThreads());
    }

    /** One polling cycle: claim a batch, deliver it in parallel, wait for the batch to finish. */
    @Scheduled(fixedDelay = 1000)
    public void tick() {
        List<ClaimedDelivery> batch = claims.claimBatch(props.batchSize(), props.leaseSeconds());
        List<CompletableFuture<Void>> futures = batch.stream()
                .map(d -> CompletableFuture.runAsync(() -> deliver(d), executor))
                .toList();
        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
    }

    /** Recovers rows left IN_PROGRESS by a crashed worker. */
    @Scheduled(fixedDelay = 30_000)
    public void reap() {
        int reaped = claims.reapExpiredLeases();
        if (reaped > 0) {
            log.warn("Reaped {} expired webhook leases", reaped);
            metrics.recordReaped(reaped);
        }
    }

    /** Stops the delivery thread pool. */
    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }

    private void deliver(ClaimedDelivery d) {
        Semaphore permits = endpointPermits.computeIfAbsent(
                d.subscriptionId(), id -> new Semaphore(props.maxConcurrentPerEndpoint()));
        if (!permits.tryAcquire()) {
            results.giveBack(d, 1);          // too many in flight for this endpoint
            return;
        }
        try {
            if (!rateLimiter.tryAcquire(d.subscriptionId(), d.rateLimitPerSec())) {
                results.giveBack(d, 1);      // over this consumer's rate limit
                return;
            }
            DeliveryResult result = sender.send(d);
            results.record(d, result);
            metrics.recordDelivery(d.eventType(), result.statusCode(), result.durationMs());
        } catch (RuntimeException e) {
            log.error("Delivery {} failed unexpectedly", d.id(), e);
            try {
                results.record(d, DeliveryResult.failure(e.toString()));
            } catch (RuntimeException inner) {
                log.error("Could not record result for delivery {}; the lease reaper will recover it", d.id(), inner);
            }
        } finally {
            permits.release();
        }
    }
}
