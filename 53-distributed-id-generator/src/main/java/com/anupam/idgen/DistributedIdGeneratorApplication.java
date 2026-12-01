package com.anupam.idgen;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Spring Boot application entry point for the Distributed ID Generator.
 * <p>
 * Demonstrates Snowflake IDs, UUID v7 (RFC 9562) and segment allocation.
 * </p>
 *
 * @author Anupam
 */
@SpringBootApplication
public class DistributedIdGeneratorApplication {

    /**
     * Application entry point that bootstraps the Spring context.
     *
     * @param args command-line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(DistributedIdGeneratorApplication.class, args);
    }
}
