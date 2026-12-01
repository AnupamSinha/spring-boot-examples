package com.anupam.authserver;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the authorization server (OAuth 2.1 / OpenID Connect provider)
 * and of the small companion resource server under {@code com.anupam.authserver.resource}.
 */
@SpringBootApplication
public class AuthorizationServerApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(AuthorizationServerApplication.class, args);
    }
}
