package com.anupam.globalratelimiter;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the global rate limiter example.
 *
 * @author Anupam
 */
@SpringBootApplication
public class GlobalRateLimiterApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(GlobalRateLimiterApplication.class, args);
    }
}
