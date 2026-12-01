package com.anupam.globalratelimiter.web;

import com.anupam.globalratelimiter.core.GuardedRateLimiter;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers the {@link RateLimitInterceptor}.
 *
 * @author Anupam
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final GuardedRateLimiter limiter;
    private final PolicyRegistry policies;

    /**
     * Creates the configuration.
     *
     * @param limiter  the guarded limiter
     * @param policies the policy registry
     */
    public WebConfig(GuardedRateLimiter limiter, PolicyRegistry policies) {
        this.limiter = limiter;
        this.policies = policies;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RateLimitInterceptor(limiter, policies));
    }
}
