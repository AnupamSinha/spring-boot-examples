package com.anupam.autoconfig;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.metrics.buffering.BufferingApplicationStartup;

/**
 * Spring Boot application entry point for the auto-configuration audit example.
 * <p>
 * {@link #main(String[])} installs a {@link BufferingApplicationStartup} so that Spring records
 * every startup step. The buffer is read by the {@code /actuator/startup} endpoint and by
 * {@link com.anupam.autoconfig.startup.StartupProfiler}.
 * </p>
 *
 * @author Anupam
 */
@SpringBootApplication
public class AutoconfigAuditApplication {

    /** Maximum number of startup steps kept in memory. Steps beyond this are not recorded. */
    static final int STARTUP_BUFFER_CAPACITY = 2048;

    /**
     * Application entry point that bootstraps the Spring context with startup recording enabled.
     *
     * @param args command-line arguments
     */
    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(AutoconfigAuditApplication.class);
        application.setApplicationStartup(new BufferingApplicationStartup(STARTUP_BUFFER_CAPACITY));
        application.run(args);
    }
}
