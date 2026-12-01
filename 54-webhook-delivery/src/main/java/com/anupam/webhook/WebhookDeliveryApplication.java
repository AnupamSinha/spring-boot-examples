package com.anupam.webhook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point for the webhook delivery example.
 *
 * @author Anupam
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class WebhookDeliveryApplication {

    /** Starts the application. */
    public static void main(String[] args) {
        SpringApplication.run(WebhookDeliveryApplication.class, args);
    }
}
