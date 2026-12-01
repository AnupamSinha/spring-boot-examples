package com.anupam.vtprod;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the virtual-threads-in-production example application.
 *
 * @author Anupam
 */
@SpringBootApplication
public class VirtualThreadsProductionApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(VirtualThreadsProductionApplication.class, args);
    }
}
