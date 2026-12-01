package com.anupam.globalratelimiter.web;

import com.anupam.globalratelimiter.core.FailMode;
import com.anupam.globalratelimiter.core.LimitConfig;

/**
 * A limit configuration together with the failure behavior of the routes that use it.
 *
 * @param config   token bucket and lease parameters
 * @param failMode behavior when the limiter cannot answer
 * @author Anupam
 */
public record RateLimitPolicy(LimitConfig config, FailMode failMode) {
}
