package com.anupam.autoconfig.startup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * Logs the slowest startup steps once the application is ready.
 * <p>
 * Only logs when the application was started through {@code main()} (which installs a
 * {@link org.springframework.boot.context.metrics.buffering.BufferingApplicationStartup}). In tests or
 * when started another way, it logs a single line saying that no startup steps were buffered.
 * </p>
 *
 * @author Anupam
 */
@Component
public class StartupProfileLogger implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(StartupProfileLogger.class);

    private final int topN;

    /**
     * Creates the logger.
     *
     * @param topN number of slowest steps to log, from {@code autoconfig-audit.startup.top-n}
     */
    public StartupProfileLogger(@Value("${autoconfig-audit.startup.top-n:10}") int topN) {
        this.topN = topN;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        StartupProfiler.from(event.getApplicationContext().getApplicationStartup())
                .ifPresentOrElse(
                        profiler -> log.info(profiler.format(topN)),
                        () -> log.info("Startup steps are not buffered; install a BufferingApplicationStartup "
                                + "in main() to see the slowest steps"));
    }
}
