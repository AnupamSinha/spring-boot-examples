package com.anupam.taskqueue;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the task queue example.
 *
 * @author Anupam
 */
@SpringBootApplication
public class TaskQueueApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(TaskQueueApplication.class, args);
    }
}
