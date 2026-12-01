package com.anupam.clickhouse;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the ClickHouse analytics example.
 *
 * @author Anupam
 */
@SpringBootApplication
public class ClickHouseAnalyticsApplication {

    /** Starts the application. */
    public static void main(String[] args) {
        SpringApplication.run(ClickHouseAnalyticsApplication.class, args);
    }
}
