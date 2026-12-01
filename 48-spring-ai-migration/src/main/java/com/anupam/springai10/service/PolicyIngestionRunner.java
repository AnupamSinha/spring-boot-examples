package com.anupam.springai10.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Ingests the policy documents at startup when {@code supportbot.ingest-on-startup} is true.
 *
 * <p>With a real embedding model this makes one embedding request per batch of chunks.
 */
@Component
@ConditionalOnProperty(name = "supportbot.ingest-on-startup", havingValue = "true", matchIfMissing = true)
public class PolicyIngestionRunner implements ApplicationRunner {

    private final PolicyIngestionService ingestionService;

    /**
     * Creates the runner.
     *
     * @param ingestionService the ingestion service
     */
    public PolicyIngestionRunner(PolicyIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @Override
    public void run(ApplicationArguments args) {
        ingestionService.ingest();
    }
}
