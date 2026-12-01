package com.anupam.ollama.routing;

import com.anupam.ollama.error.LlmUnavailableException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends requests to the local model first and falls back to a cloud backend according to a
 * {@link RoutingPolicy}. The local call has a timeout. When it expires the router stops waiting and moves on,
 * but the underlying HTTP call may keep running until its own read timeout.
 */
public class HybridRouter implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(HybridRouter.class);

    private final RoutingPolicy policy;
    private final LlmBackend local;
    private final LlmBackend cloud;
    private final Duration localTimeout;
    private final ExecutorService executor;
    private final Counter fallbackCounter;

    /**
     * Creates the router.
     *
     * @param policy       the routing policy
     * @param local        the local backend
     * @param cloud        the cloud backend
     * @param localTimeout how long to wait for the local backend
     * @param executor     executor used to run the local call so it can be abandoned on timeout. The router
     *                     takes ownership and shuts it down in {@link #close()}
     * @param registry     meter registry for the fallback counter
     */
    public HybridRouter(RoutingPolicy policy, LlmBackend local, LlmBackend cloud, Duration localTimeout,
                        ExecutorService executor, MeterRegistry registry) {
        this.policy = policy;
        this.local = local;
        this.cloud = cloud;
        this.localTimeout = localTimeout;
        this.executor = executor;
        this.fallbackCounter = Counter.builder("llm.route.fallback").register(registry);
    }

    /**
     * Answers a message.
     *
     * @param message   the user message
     * @param sensitive true if the message must not leave the local machine
     * @return the answer and how it was routed
     * @throws LlmUnavailableException if the primary route failed and no fallback is allowed, or both failed
     */
    public RoutedResponse respond(String message, boolean sensitive) {
        RoutingDecision decision = policy.decide(message, sensitive, cloud.available());
        log.info("Routing decision: primary={} fallback={} reason={}", decision.primary(), decision.fallback(),
                decision.reason());
        try {
            String reply = call(decision.primary(), message);
            return new RoutedResponse(reply, backend(decision.primary()).name(), false, decision.reason(),
                    decision.complexity());
        } catch (RuntimeException primaryFailure) {
            if (decision.fallback() == null) {
                throw new LlmUnavailableException(backend(decision.primary()).name() + " backend failed ("
                        + primaryFailure.getMessage() + ") and no fallback is allowed for this request",
                        primaryFailure);
            }
            log.warn("{} backend failed, falling back to {}: {}", decision.primary(), decision.fallback(),
                    primaryFailure.getMessage());
            fallbackCounter.increment();
            try {
                String reply = call(decision.fallback(), message);
                return new RoutedResponse(reply, backend(decision.fallback()).name(), true,
                        decision.reason() + "; primary failed", decision.complexity());
            } catch (RuntimeException fallbackFailure) {
                LlmUnavailableException e = new LlmUnavailableException(
                        "Both backends failed. " + decision.primary() + ": " + primaryFailure.getMessage()
                                + "; " + decision.fallback() + ": " + fallbackFailure.getMessage(),
                        fallbackFailure);
                e.addSuppressed(primaryFailure);
                throw e;
            }
        }
    }

    /** Stops the executor that runs local calls. */
    @Override
    public void close() {
        executor.shutdownNow();
    }

    private LlmBackend backend(Route route) {
        return route == Route.LOCAL ? local : cloud;
    }

    private String call(Route route, String message) {
        LlmBackend backend = backend(route);
        if (route == Route.CLOUD) {
            return backend.complete(message);
        }
        CompletableFuture<String> future = CompletableFuture.supplyAsync(() -> backend.complete(message), executor);
        try {
            return future.get(localTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new IllegalStateException("local backend timed out after " + localTimeout, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            throw new IllegalStateException("interrupted while waiting for the local backend", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            throw cause instanceof RuntimeException re ? re : new IllegalStateException(cause);
        }
    }
}
