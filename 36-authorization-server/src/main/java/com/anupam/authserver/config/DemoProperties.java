package com.anupam.authserver.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration of the authorization server.
 *
 * @param issuer value of the {@code iss} claim and of the issuer in the discovery documents
 * @param demo   demo-only credentials used to seed clients and users
 */
@ConfigurationProperties(prefix = "authserver")
public record DemoProperties(String issuer, Demo demo) {

    /**
     * Demo-only plaintext credentials. They are BCrypt-encoded before being stored and must
     * not be used outside of a demo.
     *
     * @param clientSecret secret of the confidential and machine-to-machine demo clients
     * @param userPassword password of the demo users
     */
    public record Demo(String clientSecret, String userPassword) {
    }
}
