package com.anupam.authserver.resource;

import java.util.List;
import java.util.Map;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Small API protected by the resource-server chain. It returns fixed demo data.
 */
@RestController
@RequestMapping("/api")
public class ApiController {

    /**
     * Unauthenticated health probe.
     *
     * @return a status map
     */
    @GetMapping("/public/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    /**
     * Echoes the identity claims of the presented token.
     *
     * @param jwt the validated token
     * @return subject, roles, permissions and tenant of the token
     */
    @GetMapping("/whoami")
    public Map<String, Object> whoami(@AuthenticationPrincipal Jwt jwt) {
        return Map.of(
                "sub", jwt.getSubject(),
                "roles", jwt.getClaimAsStringList("roles"),
                "permissions", jwt.getClaimAsStringList("permissions"),
                "tenant_id", String.valueOf(jwt.getClaimAsString("tenant_id")));
    }

    /**
     * Demo payments; requires the {@code payments:read} permission or the ADMIN role.
     *
     * @return fixed payments
     */
    @GetMapping("/payments")
    public List<Map<String, Object>> payments() {
        return List.of(Map.of("id", 1, "amount", "99.99", "customerId", "cust-123"));
    }

    /**
     * Demo user list; requires the ADMIN role.
     *
     * @return fixed usernames
     */
    @GetMapping("/admin/users")
    public List<String> users() {
        return List.of("alice", "bob");
    }
}
