package com.anupam.globalratelimiter.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * Demo endpoints, one per failure mode.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api")
public class ApiController {

    /**
     * Endpoint without a rate limit.
     *
     * @return a message and timestamp
     */
    @GetMapping("/public")
    public Map<String, Object> publicEndpoint() {
        return Map.of("message", "No rate limit", "timestamp", Instant.now().toString());
    }

    /**
     * Endpoint with the {@code standard} policy (fail open).
     *
     * @return a message and timestamp
     */
    @GetMapping("/standard")
    @RateLimited("standard")
    public Map<String, Object> standard() {
        return Map.of("message", "standard policy", "timestamp", Instant.now().toString());
    }

    /**
     * Endpoint with the {@code login} policy (fail closed).
     *
     * @return a message and timestamp
     */
    @GetMapping("/login")
    @RateLimited("login")
    public Map<String, Object> login() {
        return Map.of("message", "login policy", "timestamp", Instant.now().toString());
    }

    /**
     * Endpoint with the {@code report} policy (local share fallback).
     *
     * @return a message and timestamp
     */
    @GetMapping("/report")
    @RateLimited("report")
    public Map<String, Object> report() {
        return Map.of("message", "report policy", "timestamp", Instant.now().toString());
    }
}
