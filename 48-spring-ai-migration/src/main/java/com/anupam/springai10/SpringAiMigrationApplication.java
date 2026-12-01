package com.anupam.springai10;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point of the Spring AI 1.0 GA support bot example.
 *
 * <p>The application needs {@code OPENAI_API_KEY} in the environment to start with the default
 * configuration. The tests replace the model with scripted fakes and need no key.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class SpringAiMigrationApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(SpringAiMigrationApplication.class, args);
    }
}
