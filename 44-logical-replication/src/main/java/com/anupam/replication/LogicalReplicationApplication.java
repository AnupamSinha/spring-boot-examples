package com.anupam.replication;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point. Application-side companion to the PostgreSQL logical replication migration lab: a routing
 * DataSource, a write gate and a cutover state machine, plus verification and lag reporting.
 *
 * @author Anupam
 */
@SpringBootApplication
public class LogicalReplicationApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(LogicalReplicationApplication.class, args);
    }
}
