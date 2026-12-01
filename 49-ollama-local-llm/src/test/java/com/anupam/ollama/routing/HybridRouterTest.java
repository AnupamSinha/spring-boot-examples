package com.anupam.ollama.routing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.ollama.error.LlmUnavailableException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HybridRouterTest {

    /** A backend whose behaviour is a lambda, with a call counter. */
    static class StubBackend implements LlmBackend {
        final String name;
        final boolean available;
        final Function<String, String> behaviour;
        final AtomicInteger calls = new AtomicInteger();

        StubBackend(String name, boolean available, Function<String, String> behaviour) {
            this.name = name;
            this.available = available;
            this.behaviour = behaviour;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public boolean available() {
            return available;
        }

        @Override
        public String complete(String prompt) {
            calls.incrementAndGet();
            return behaviour.apply(prompt);
        }
    }

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @AfterEach
    void shutdown() {
        executor.shutdownNow();
    }

    private HybridRouter router(LlmBackend local, LlmBackend cloud, Duration timeout) {
        return new HybridRouter(new RoutingPolicy(5, true), local, cloud, timeout, executor, registry);
    }

    private static String fail(String ignored) {
        throw new IllegalStateException("boom");
    }

    @Test
    void simpleRequestIsAnsweredLocally() {
        StubBackend local = new StubBackend("local", true, p -> "local answer");
        StubBackend cloud = new StubBackend("cloud", true, p -> "cloud answer");

        RoutedResponse r = router(local, cloud, Duration.ofSeconds(2)).respond("hi", false);

        assertThat(r.reply()).isEqualTo("local answer");
        assertThat(r.backend()).isEqualTo("local");
        assertThat(r.fellBack()).isFalse();
        assertThat(cloud.calls).hasValue(0);
    }

    @Test
    void localFailureFallsBackToCloudAndCountsIt() {
        StubBackend local = new StubBackend("local", true, HybridRouterTest::fail);
        StubBackend cloud = new StubBackend("cloud", true, p -> "cloud answer");

        RoutedResponse r = router(local, cloud, Duration.ofSeconds(2)).respond("hi", false);

        assertThat(r.reply()).isEqualTo("cloud answer");
        assertThat(r.backend()).isEqualTo("cloud");
        assertThat(r.fellBack()).isTrue();
        assertThat(registry.get("llm.route.fallback").counter().count()).isEqualTo(1.0);
    }

    @Test
    void localTimeoutFallsBackToCloud() {
        StubBackend local = new StubBackend("local", true, p -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "too late";
        });
        StubBackend cloud = new StubBackend("cloud", true, p -> "cloud answer");

        long start = System.nanoTime();
        RoutedResponse r = router(local, cloud, Duration.ofMillis(150)).respond("hi", false);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(r.backend()).isEqualTo("cloud");
        assertThat(r.fellBack()).isTrue();
        assertThat(elapsed).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void complexRequestGoesToCloudFirst() {
        StubBackend local = new StubBackend("local", true, p -> "local answer");
        StubBackend cloud = new StubBackend("cloud", true, p -> "cloud answer");

        RoutedResponse r = router(local, cloud, Duration.ofSeconds(2))
                .respond("Explain " + "x".repeat(300), false);

        assertThat(r.backend()).isEqualTo("cloud");
        assertThat(r.fellBack()).isFalse();
        assertThat(local.calls).hasValue(0);
    }

    @Test
    void failedCloudCallFallsBackToLocalForComplexRequests() {
        StubBackend local = new StubBackend("local", true, p -> "local answer");
        StubBackend cloud = new StubBackend("cloud", true, HybridRouterTest::fail);

        RoutedResponse r = router(local, cloud, Duration.ofSeconds(2))
                .respond("Explain " + "x".repeat(300), false);

        assertThat(r.backend()).isEqualTo("local");
        assertThat(r.fellBack()).isTrue();
    }

    @Test
    void sensitiveRequestFailsClosedInsteadOfUsingTheCloud() {
        StubBackend local = new StubBackend("local", true, HybridRouterTest::fail);
        StubBackend cloud = new StubBackend("cloud", true, p -> "cloud answer");

        assertThatThrownBy(() -> router(local, cloud, Duration.ofSeconds(2)).respond("secret", true))
                .isInstanceOf(LlmUnavailableException.class)
                .hasMessageContaining("no fallback");
        assertThat(cloud.calls).hasValue(0);
    }

    @Test
    void disabledCloudMeansLocalFailureIsReported() {
        StubBackend local = new StubBackend("local", true, HybridRouterTest::fail);
        StubBackend cloud = new StubBackend("cloud", false, p -> "cloud answer");

        assertThatThrownBy(() -> router(local, cloud, Duration.ofSeconds(2)).respond("hi", false))
                .isInstanceOf(LlmUnavailableException.class);
        assertThat(cloud.calls).hasValue(0);
    }

    @Test
    void bothBackendsFailingReportsBoth() {
        StubBackend local = new StubBackend("local", true, HybridRouterTest::fail);
        StubBackend cloud = new StubBackend("cloud", true, HybridRouterTest::fail);

        assertThatThrownBy(() -> router(local, cloud, Duration.ofSeconds(2)).respond("hi", false))
                .isInstanceOf(LlmUnavailableException.class)
                .hasMessageContaining("Both backends failed");
    }
}
