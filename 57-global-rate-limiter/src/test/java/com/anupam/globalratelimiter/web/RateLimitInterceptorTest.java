package com.anupam.globalratelimiter.web;

import com.anupam.globalratelimiter.core.CentralBucket;
import com.anupam.globalratelimiter.core.FailMode;
import com.anupam.globalratelimiter.core.GuardedRateLimiter;
import com.anupam.globalratelimiter.core.LeasingRateLimiter;
import com.anupam.globalratelimiter.core.LimitConfig;
import com.anupam.globalratelimiter.core.MutableClock;
import com.anupam.globalratelimiter.memory.InMemoryCentralBucket;
import com.anupam.globalratelimiter.memory.InMemoryLeaseStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Header and 429 behaviour through MockMvc, with in-memory stores and a fake clock. No Redis.
 *
 * @author Anupam
 */
class RateLimitInterceptorTest {

    private final MutableClock clock = new MutableClock(1_000_000L);
    private final AtomicBoolean centralDown = new AtomicBoolean();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        InMemoryCentralBucket bucket = new InMemoryCentralBucket(clock);
        CentralBucket central = (key, cap, rate, req) -> {
            if (centralDown.get()) {
                throw new IllegalStateException("central down");
            }
            return bucket.take(key, cap, rate, req);
        };
        LeasingRateLimiter limiter = new LeasingRateLimiter(new InMemoryLeaseStore(clock), central, Runnable::run, 1);
        GuardedRateLimiter guard = new GuardedRateLimiter(limiter, clock, 2);

        PolicyRegistry registry = new PolicyRegistry(Map.of(
                "standard", new RateLimitPolicy(new LimitConfig("standard", 3, 0.1, 3, 0, 60_000), FailMode.OPEN),
                "login", new RateLimitPolicy(new LimitConfig("login", 2, 0.1, 2, 0, 60_000), FailMode.CLOSED),
                "report", new RateLimitPolicy(new LimitConfig("report", 4, 0.1, 2, 0, 60_000), FailMode.LOCAL_SHARE)));

        mvc = MockMvcBuilders.standaloneSetup(new ApiController())
                .addInterceptors(new RateLimitInterceptor(guard, registry))
                .build();
    }

    @Test
    void unannotatedRouteHasNoHeaders() throws Exception {
        mvc.perform(get("/api/public"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("RateLimit"))
                .andExpect(header().doesNotExist("RateLimit-Policy"));
    }

    @Test
    void allowedRequestCarriesRateLimitHeaders() throws Exception {
        mvc.perform(get("/api/standard"))
                .andExpect(status().isOk())
                .andExpect(header().string("RateLimit-Policy", "\"standard\";q=1;w=1"))
                .andExpect(header().string("RateLimit", "\"standard\";a=2;w=1"));
    }

    @Test
    void overLimitReturns429WithRetryAfterAndJsonBody() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/standard")).andExpect(status().isOk());
        }
        mvc.perform(get("/api/standard"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.title").value("Too Many Requests"));
    }

    @Test
    void retryAfterComesFromTheCentralBucketWhenKnown() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/standard")).andExpect(status().isOk());
        }
        clock.advance(2); // lets the 1 ms renewal lock expire; central refills 0.1 tokens/s
        String retryAfter = mvc.perform(get("/api/standard"))
                .andExpect(status().isTooManyRequests())
                .andReturn().getResponse().getHeader("Retry-After");
        assertThat(Integer.parseInt(retryAfter)).isGreaterThanOrEqualTo(9); // about 10 s for one token
    }

    @Test
    void clientsAreLimitedIndependentlyByApiKey() throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(get("/api/login").header("X-API-Key", "alice")).andExpect(status().isOk());
        }
        mvc.perform(get("/api/login").header("X-API-Key", "alice")).andExpect(status().isTooManyRequests());
        mvc.perform(get("/api/login").header("X-API-Key", "bob")).andExpect(status().isOk());
    }

    @Test
    void failOpenRouteAllowsWhenCentralIsDownAndOmitsRemainingHeader() throws Exception {
        centralDown.set(true);
        mvc.perform(get("/api/standard"))
                .andExpect(status().isOk())
                .andExpect(header().exists("RateLimit-Policy"))
                .andExpect(header().doesNotExist("RateLimit"));
    }

    @Test
    void failClosedRouteReturns429WhenCentralIsDown() throws Exception {
        centralDown.set(true);
        mvc.perform(get("/api/login"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "1"));
    }

    @Test
    void localShareRouteServesOnlyThisPopsShareWhenCentralIsDown() throws Exception {
        centralDown.set(true);
        // capacity 4 over 2 POPs -> 2 tokens
        mvc.perform(get("/api/report")).andExpect(status().isOk());
        mvc.perform(get("/api/report")).andExpect(status().isOk());
        mvc.perform(get("/api/report")).andExpect(status().isTooManyRequests());
    }

    @Test
    void existingLeaseKeepsServingWhileCentralIsDown() throws Exception {
        mvc.perform(get("/api/standard")).andExpect(status().isOk()); // creates a lease of 3
        centralDown.set(true);
        mvc.perform(get("/api/standard"))
                .andExpect(status().isOk())
                .andExpect(header().exists("RateLimit")); // answered by the lease, not by a fail mode
    }
}
