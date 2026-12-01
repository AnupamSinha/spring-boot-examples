package com.anupam.ollama.routing;

import com.anupam.ollama.config.LlmProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * Wires the router and the cloud backend.
 */
@Configuration
public class RoutingConfig {

    /**
     * Creates the cloud backend. It reports itself unavailable unless {@code llm.cloud.enabled} is true and a
     * base URL and model are set.
     *
     * @param properties application settings
     * @param builder    the Boot-configured REST client builder
     * @return the cloud backend
     */
    @Bean
    public CloudBackend cloudBackend(LlmProperties properties, RestClient.Builder builder) {
        LlmProperties.Cloud cloud = properties.cloud();
        RestClient client = cloud.enabled() && !cloud.baseUrl().isBlank()
                ? builder.baseUrl(cloud.baseUrl()).build()
                : null;
        return new CloudBackend(cloud, client);
    }

    /**
     * Creates the router. The router owns its executor, which is deliberately not a separate bean: an
     * {@code Executor} bean would make Spring Boot skip its own {@code applicationTaskExecutor}, and Spring MVC
     * would then run streaming responses on {@code SimpleAsyncTaskExecutor}.
     *
     * @param properties application settings
     * @param local      the local backend
     * @param cloud      the cloud backend
     * @param registry   the meter registry
     * @return the router
     */
    @Bean(destroyMethod = "close")
    public HybridRouter hybridRouter(LlmProperties properties, LocalBackend local, CloudBackend cloud,
                                     MeterRegistry registry) {
        LlmProperties.Routing routing = properties.routing();
        RoutingPolicy policy = new RoutingPolicy(routing.complexityThreshold(), routing.cloudFallback());
        return new HybridRouter(policy, local, cloud, routing.localTimeout(),
                Executors.newVirtualThreadPerTaskExecutor(), registry);
    }
}
