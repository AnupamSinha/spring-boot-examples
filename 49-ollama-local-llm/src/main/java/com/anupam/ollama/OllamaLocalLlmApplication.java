package com.anupam.ollama;

import com.anupam.ollama.config.LlmProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entry point for the local LLM demo: Spring AI talking to an Ollama server.
 */
@SpringBootApplication
@EnableConfigurationProperties(LlmProperties.class)
public class OllamaLocalLlmApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(OllamaLocalLlmApplication.class, args);
    }
}
