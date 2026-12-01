package com.anupam.jpavsjooq.seed;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Loads the sample dataset at startup so the endpoints return data. Disabled in tests with
 * {@code app.demo-data.enabled=false}; tests load the dataset themselves.
 *
 * @author Anupam
 */
@Component
@ConditionalOnProperty(name = "app.demo-data.enabled", havingValue = "true", matchIfMissing = true)
public class DemoDataRunner implements ApplicationRunner {

    private final SampleDataLoader loader;

    /**
     * Creates the runner.
     *
     * @param loader the dataset loader
     */
    public DemoDataRunner(SampleDataLoader loader) {
        this.loader = loader;
    }

    @Override
    public void run(ApplicationArguments args) {
        loader.reload();
    }
}
