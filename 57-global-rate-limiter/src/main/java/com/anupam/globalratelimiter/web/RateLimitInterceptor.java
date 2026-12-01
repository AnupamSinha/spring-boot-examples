package com.anupam.globalratelimiter.web;

import com.anupam.globalratelimiter.core.Decision;
import com.anupam.globalratelimiter.core.GuardedRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * Enforces {@link RateLimited} policies. Adds {@code RateLimit-Policy} and {@code RateLimit}
 * headers (format of IETF draft draft-ietf-httpapi-ratelimit-headers, which may still change), and
 * answers 429 with {@code Retry-After} and a JSON body when a request is denied.
 *
 * <p>The {@code RateLimit} remaining value comes from the local lease, so it is a hint and not a
 * global figure. It is left out when the answer came from a fail mode.</p>
 *
 * @author Anupam
 */
public class RateLimitInterceptor implements HandlerInterceptor {

    private static final String PROBLEM_BODY =
            "{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429}";

    private final GuardedRateLimiter limiter;
    private final PolicyRegistry policies;

    /**
     * Creates the interceptor.
     *
     * @param limiter  the guarded limiter
     * @param policies the policy registry
     */
    public RateLimitInterceptor(GuardedRateLimiter limiter, PolicyRegistry policies) {
        this.limiter = limiter;
        this.policies = policies;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        RateLimited annotation = method.getMethodAnnotation(RateLimited.class);
        if (annotation == null) {
            annotation = AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), RateLimited.class);
        }
        if (annotation == null) {
            return true;
        }

        RateLimitPolicy policy = policies.get(annotation.value());
        Decision decision = limiter.check(ClientIdentifier.tagFor(request), policy.config(), policy.failMode());

        long quota = (long) Math.ceil(policy.config().ratePerSec());
        response.setHeader("RateLimit-Policy", "\"" + policy.config().name() + "\";q=" + quota + ";w=1");
        if (!decision.fallback()) {
            response.setHeader("RateLimit", "\"" + policy.config().name() + "\";a=" + decision.remaining() + ";w=1");
        }

        if (decision.allowed()) {
            return true;
        }
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, Integer.toString(decision.retryAfterSeconds()));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write(PROBLEM_BODY);
        return false;
    }
}
