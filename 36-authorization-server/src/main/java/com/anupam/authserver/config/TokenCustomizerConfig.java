package com.anupam.authserver.config;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.oidc.endpoint.OidcParameterNames;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;

/**
 * Adds application claims to JWT access tokens and basic profile claims to ID tokens.
 *
 * <p>Access tokens get {@code roles}, {@code permissions}, {@code tenant_id} and {@code source}.
 * For user tokens, authorities starting with {@code ROLE_} become roles and all other authorities
 * become permissions. For {@code client_credentials} tokens there is no user: roles are
 * {@code ["SERVICE"]}, permissions are derived from the granted scopes and the tenant comes from
 * the registered client's {@code tenant_id} setting.
 *
 * <p>Claim values are built as {@link ArrayList}s on purpose. The claims are persisted as JSON by
 * {@code JdbcOAuth2AuthorizationService}, and its Jackson allow-list rejects immutable
 * collections such as {@code List.of()} or {@code Stream.toList()} when the authorization is read back.
 */
@Configuration
public class TokenCustomizerConfig {

    private static final String ROLE_PREFIX = "ROLE_";

    /**
     * Token customizer applied to every JWT the server mints.
     *
     * @param tenants tenant lookup for demo users
     * @return the customizer
     */
    @Bean
    public OAuth2TokenCustomizer<JwtEncodingContext> jwtTokenCustomizer(TenantDirectory tenants) {
        return context -> {
            if (OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
                customizeAccessToken(context, tenants);
            } else if (OidcParameterNames.ID_TOKEN.equals(context.getTokenType().getValue())) {
                String username = context.getPrincipal().getName();
                context.getClaims()
                        .claim("email", username + "@example.com")
                        .claim("name", capitalize(username));
            }
        };
    }

    private void customizeAccessToken(JwtEncodingContext context, TenantDirectory tenants) {
        List<String> roles;
        List<String> permissions;
        String tenant;
        if (AuthorizationGrantType.CLIENT_CREDENTIALS.equals(context.getAuthorizationGrantType())) {
            roles = new ArrayList<>(List.of("SERVICE"));
            permissions = context.getAuthorizedScopes().stream()
                    .map(scope -> "payments:" + scope).sorted()
                    .collect(Collectors.toCollection(ArrayList::new));
            tenant = context.getRegisteredClient().getClientSettings()
                    .getSetting(ClientRegistrationInitializer.TENANT_SETTING);
        } else {
            Authentication principal = context.getPrincipal();
            List<String> authorities = principal.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority).toList();
            roles = authorities.stream().filter(a -> a.startsWith(ROLE_PREFIX))
                    .map(a -> a.substring(ROLE_PREFIX.length()))
                    .collect(Collectors.toCollection(ArrayList::new));
            permissions = authorities.stream().filter(a -> !a.startsWith(ROLE_PREFIX))
                    .collect(Collectors.toCollection(ArrayList::new));
            tenant = tenants.tenantOf(principal.getName()).orElse(null);
        }
        context.getClaims().claim("roles", roles);
        context.getClaims().claim("permissions", permissions);
        if (tenant != null) {
            context.getClaims().claim("tenant_id", tenant);
        }
        context.getClaims().claim("source", "spring-authorization-server");
    }

    private static String capitalize(String value) {
        return value == null || value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }
}
