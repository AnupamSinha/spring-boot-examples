package com.anupam.agent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point for the production AI agent example.
 *
 * @author Anupam
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class ProductionAgentApplication {

    /** Starts the application. Requires the OPENAI_API_KEY environment variable. */
    public static void main(String[] args) {
        SpringApplication.run(ProductionAgentApplication.class, args);
    }
}
