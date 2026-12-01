package com.anupam.pg17;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point. Shows PostgreSQL 17 features (MERGE ... RETURNING, JSON_TABLE, COPY ... ON_ERROR,
 * UUID and monitoring functions) behind small REST endpoints that use {@code JdbcClient}.
 *
 * @author Anupam
 */
@SpringBootApplication
public class Postgres17Application {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(Postgres17Application.class, args);
    }
}
