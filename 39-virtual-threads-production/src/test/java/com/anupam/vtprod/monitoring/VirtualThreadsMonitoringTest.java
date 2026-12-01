package com.anupam.vtprod.monitoring;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class VirtualThreadsMonitoringTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private MeterRegistry registry;

    @Autowired
    private RequestThreadStats stats;

    @Test
    @SuppressWarnings("unchecked")
    void endpointReportsRequestsHandledOnVirtualThreads() {
        long before = stats.virtualTotal();
        rest.getForObject("/api/thread", String.class);

        Map<String, Object> body = rest.getForObject("/actuator/vtthreads", Map.class);

        assertThat(body).containsEntry("virtualThreadsEnabled", true);
        assertThat(((Number) body.get("requestsOnVirtualThreads")).longValue()).isGreaterThan(before);
        assertThat(body).containsKeys("jdkFeatureVersion", "livePlatformThreads", "schedulerSystemProperties");
    }

    @Test
    void micrometerMetersAreRegistered() {
        rest.getForObject("/api/thread", String.class);

        double virtual = registry.get("vtprod.requests").tag("thread.type", "virtual")
                .functionCounter().count();

        assertThat(virtual).isGreaterThanOrEqualTo(1);
        assertThat(registry.get("vtprod.requests.inflight").gauge()).isNotNull();
    }

    @Test
    void statsClassifyThreadsAndTrackInFlight() throws Exception {
        RequestThreadStats local = new RequestThreadStats();
        boolean onPlatform = local.requestStarted();
        local.requestFinished(onPlatform);

        boolean[] onVirtual = new boolean[1];
        Thread.ofVirtual().start(() -> {
            onVirtual[0] = local.requestStarted();
            assertThat(local.virtualInFlight()).isEqualTo(1);
            local.requestFinished(onVirtual[0]);
        }).join();

        assertThat(onPlatform).isFalse();
        assertThat(onVirtual[0]).isTrue();
        assertThat(local.platformTotal()).isEqualTo(1);
        assertThat(local.virtualTotal()).isEqualTo(1);
        assertThat(local.virtualInFlight()).isZero();
    }
}
