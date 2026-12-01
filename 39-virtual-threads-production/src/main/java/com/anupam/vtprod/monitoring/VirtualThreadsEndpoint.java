package com.anupam.vtprod.monitoring;

import java.lang.management.ManagementFactory;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Actuator endpoint {@code /actuator/vtthreads} summarising virtual thread usage that can be read
 * through supported APIs.
 *
 * @author Anupam
 */
@Component
@Endpoint(id = "vtthreads")
public class VirtualThreadsEndpoint {

    private static final String[] SCHEDULER_PROPERTIES = {
        "jdk.virtualThreadScheduler.parallelism",
        "jdk.virtualThreadScheduler.maxPoolSize",
        "jdk.virtualThreadScheduler.minRunnable"
    };

    private final RequestThreadStats stats;
    private final Environment environment;

    /**
     * Creates the endpoint.
     *
     * @param stats       request statistics
     * @param environment Spring environment
     */
    public VirtualThreadsEndpoint(RequestThreadStats stats, Environment environment) {
        this.stats = stats;
        this.environment = environment;
    }

    /**
     * Returns the summary.
     *
     * @return a map of values
     */
    @ReadOperation
    public Map<String, Object> summary() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("virtualThreadsEnabled",
                environment.getProperty("spring.threads.virtual.enabled", Boolean.class, false));
        result.put("jdkFeatureVersion", Runtime.version().feature());
        result.put("requestsOnVirtualThreads", stats.virtualTotal());
        result.put("requestsOnPlatformThreads", stats.platformTotal());
        result.put("requestsInFlightOnVirtualThreads", stats.virtualInFlight());
        // ThreadMXBean reports platform threads only.
        result.put("livePlatformThreads", ManagementFactory.getThreadMXBean().getThreadCount());
        result.put("availableProcessors", Runtime.getRuntime().availableProcessors());
        Map<String, String> scheduler = new LinkedHashMap<>();
        for (String name : SCHEDULER_PROPERTIES) {
            scheduler.put(name, System.getProperty(name));
        }
        result.put("schedulerSystemProperties", scheduler);
        return result;
    }
}
