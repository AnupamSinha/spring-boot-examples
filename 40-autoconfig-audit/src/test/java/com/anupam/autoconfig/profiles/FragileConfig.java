package com.anupam.autoconfig.profiles;

import org.springframework.context.annotation.Bean;

/**
 * Test-only configuration with a bean that fails while it is created, standing in for a broken
 * client or an unreachable downstream system.
 * <p>
 * Deliberately not annotated with {@code @Configuration} and not nested in a test class: it is
 * passed explicitly to {@code SpringApplicationBuilder}, and must not be picked up by the
 * component scan of the other tests or be mistaken for a test's default configuration.
 * </p>
 *
 * @author Anupam
 */
class FragileConfig {

    @Bean
    FragileService fragileService() {
        return new FragileService();
    }

    /** A service whose constructor always throws. */
    static class FragileService {
        FragileService() {
            throw new IllegalStateException("downstream system unavailable");
        }
    }
}
