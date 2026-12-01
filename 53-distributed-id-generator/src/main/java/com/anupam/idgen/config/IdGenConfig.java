package com.anupam.idgen.config;

import com.anupam.idgen.service.SnowflakeIdGenerator;
import com.anupam.idgen.service.UuidV7Generator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Wires the ID generators using the validated {@link IdGenProperties}.
 *
 * @author Anupam
 */
@Configuration
@EnableConfigurationProperties(IdGenProperties.class)
public class IdGenConfig {

    private static final Logger log = LoggerFactory.getLogger(IdGenConfig.class);

    /**
     * System UTC clock shared by the generators.
     *
     * @return the system clock
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Creates the Snowflake generator for this instance's machine ID. The machine ID is
     * logged so that two instances sharing an ID can be spotted.
     *
     * @param properties validated configuration
     * @param clock      time source
     * @return the generator
     */
    @Bean
    public SnowflakeIdGenerator snowflakeIdGenerator(IdGenProperties properties, Clock clock) {
        log.info("Snowflake generator using machine ID {}", properties.machineId());
        return new SnowflakeIdGenerator(properties.machineId(), clock, properties.maxBackwardMs());
    }

    /**
     * Creates the UUID v7 generator.
     *
     * @param clock time source
     * @return the generator
     */
    @Bean
    public UuidV7Generator uuidV7Generator(Clock clock) {
        return new UuidV7Generator(clock);
    }
}
