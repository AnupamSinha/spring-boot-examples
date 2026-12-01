package com.anupam.redisstreams;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point. Scheduling is enabled for the pending-entries recovery job.
 *
 * @author Anupam
 */
@SpringBootApplication
@EnableScheduling
public class RedisStreamsApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(RedisStreamsApplication.class, args);
    }
}
