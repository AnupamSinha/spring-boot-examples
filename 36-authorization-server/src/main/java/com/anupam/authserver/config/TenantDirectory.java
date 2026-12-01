package com.anupam.authserver.config;

import java.util.Map;
import java.util.Optional;

/**
 * Maps demo usernames to tenant IDs. The tenant is kept outside {@code UserDetails} on
 * purpose: the principal is persisted as JSON by {@code JdbcOAuth2AuthorizationService},
 * and only standard Spring Security user types are on its Jackson allow-list.
 */
public class TenantDirectory {

    private final Map<String, String> tenantByUsername;

    /**
     * Creates a directory.
     *
     * @param tenantByUsername tenant ID per username
     */
    public TenantDirectory(Map<String, String> tenantByUsername) {
        this.tenantByUsername = Map.copyOf(tenantByUsername);
    }

    /**
     * Looks up the tenant of a user.
     *
     * @param username the username
     * @return the tenant ID, or empty when the user is unknown
     */
    public Optional<String> tenantOf(String username) {
        return Optional.ofNullable(tenantByUsername.get(username));
    }
}
