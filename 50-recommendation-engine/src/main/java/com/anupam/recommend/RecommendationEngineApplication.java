package com.anupam.recommend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Reference recommendation engine: item-based collaborative filtering,
 * tag-based content similarity and a weighted hybrid of the two.
 *
 * @author Anupam
 */
@SpringBootApplication
public class RecommendationEngineApplication {

    /**
     * Starts the application.
     *
     * @param args command-line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(RecommendationEngineApplication.class, args);
    }
}
