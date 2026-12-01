package com.anupam.authserver.config;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

/**
 * Demo users and password encoding.
 *
 * <p>Users live in memory. Replace {@link #userDetailsService} with a database-backed
 * {@code UserDetailsService} for real use; the authorization server only needs the bean.
 */
@Configuration
@EnableConfigurationProperties(DemoProperties.class)
public class UserConfig {

    /**
     * Delegating encoder; new passwords are stored as {@code {bcrypt}...}.
     *
     * @return the password encoder
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * Two demo users. {@code alice} is an admin, {@code bob} a regular user. Authorities starting with
     * {@code ROLE_} become the {@code roles} claim, all others become the {@code permissions} claim.
     *
     * @param props   demo credentials
     * @param encoder password encoder
     * @return the user store
     */
    @Bean
    public UserDetailsService userDetailsService(DemoProperties props, PasswordEncoder encoder) {
        String password = encoder.encode(props.demo().userPassword());
        List<GrantedAuthority> aliceAuthorities = AuthorityUtils.createAuthorityList(
                "ROLE_ADMIN", "ROLE_USER", "payments:read", "payments:write", "users:manage");
        List<GrantedAuthority> bobAuthorities = AuthorityUtils.createAuthorityList(
                "ROLE_USER", "payments:read");
        return new InMemoryUserDetailsManager(
                User.withUsername("alice").password(password).authorities(aliceAuthorities).build(),
                User.withUsername("bob").password(password).authorities(bobAuthorities).build());
    }

    /**
     * Tenant of each demo user.
     *
     * @return the tenant directory
     */
    @Bean
    public TenantDirectory tenantDirectory() {
        return new TenantDirectory(Map.of("alice", "acme", "bob", "globex"));
    }
}
