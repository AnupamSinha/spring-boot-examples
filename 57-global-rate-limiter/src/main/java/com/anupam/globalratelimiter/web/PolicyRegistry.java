package com.anupam.globalratelimiter.web;

import com.anupam.globalratelimiter.config.RateLimiterProperties;
import com.anupam.globalratelimiter.core.LimitConfig;

import java.util.HashMap;
import java.util.Map;

/**
 * Looks up policies by name.
 *
 * @author Anupam
 */
public class PolicyRegistry {

    private final Map<String, RateLimitPolicy> policies;

    /**
     * Creates a registry.
     *
     * @param policies policies by name
     */
    public PolicyRegistry(Map<String, RateLimitPolicy> policies) {
        this.policies = Map.copyOf(policies);
    }

    /**
     * Builds a registry from bound properties. Invalid values fail at startup.
     *
     * @param props the bound properties
     * @return the registry
     */
    public static PolicyRegistry fromProperties(RateLimiterProperties props) {
        Map<String, RateLimitPolicy> map = new HashMap<>();
        props.policies().forEach((name, p) -> map.put(name, new RateLimitPolicy(
                new LimitConfig(name, p.capacity(), p.ratePerSec(), p.leaseSize(),
                        p.lowWater(), p.leaseTtl().toMillis()),
                p.failMode())));
        return new PolicyRegistry(map);
    }

    /**
     * Returns the policy with the given name.
     *
     * @param name the policy name
     * @return the policy
     * @throws IllegalStateException if no such policy is configured
     */
    public RateLimitPolicy get(String name) {
        RateLimitPolicy policy = policies.get(name);
        if (policy == null) {
            throw new IllegalStateException("No rate-limiter policy named '" + name + "'");
        }
        return policy;
    }
}
