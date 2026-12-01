package com.anupam.duckdb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point of the embedded DuckDB analytics example.
 *
 * <p>Scheduling is enabled for the periodic OLTP to DuckDB cache refresh.
 */
@SpringBootApplication
@EnableScheduling
public class DuckDbAnalyticsApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(DuckDbAnalyticsApplication.class, args);
    }
}
