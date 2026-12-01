package com.anupam.listennotify;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point. Pushes PostgreSQL LISTEN/NOTIFY events to browsers over Server-Sent Events.
 *
 * @author Anupam
 */
@SpringBootApplication
public class ListenNotifyApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(ListenNotifyApplication.class, args);
    }
}
