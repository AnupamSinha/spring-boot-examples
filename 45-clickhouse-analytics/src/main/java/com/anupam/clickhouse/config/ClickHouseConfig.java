package com.anupam.clickhouse.config;

import com.anupam.clickhouse.event.ClickHouseEventSink;
import com.anupam.clickhouse.event.EventSink;
import com.anupam.clickhouse.ingest.BatchingEventWriter;
import com.anupam.clickhouse.ingest.IngestPipeline;
import com.anupam.clickhouse.query.AnalyticsQueries;
import com.anupam.clickhouse.query.ClickHouseAnalyticsRepository;
import com.anupam.clickhouse.schema.SchemaInitializer;
import java.time.Clock;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wires the ClickHouse pieces. The {@code DataSource} and {@code JdbcTemplate} come from Spring
 * Boot's auto-configuration and the {@code spring.datasource.*} properties.
 */
@Configuration
@EnableConfigurationProperties(AnalyticsProperties.class)
public class ClickHouseConfig {

    /** UTC clock, replaceable in tests. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Applies the schema at startup unless {@code analytics.schema.auto-create=false}. */
    @Bean
    SchemaInitializer schemaInitializer(JdbcTemplate jdbc) {
        return new SchemaInitializer(jdbc);
    }

    /**
     * Runs the schema initialiser once the application context is ready. Events that arrive
     * before it finishes are buffered and retried by the writer.
     */
    @Bean
    ApplicationRunner schemaRunner(SchemaInitializer initializer, AnalyticsProperties properties) {
        return args -> {
            if (properties.schema().autoCreate()) {
                initializer.initialize();
            }
        };
    }

    /** Sink that inserts batches into the {@code events} table. */
    @Bean
    EventSink eventSink(JdbcTemplate jdbc) {
        return new ClickHouseEventSink(jdbc);
    }

    /** Flush thread plus writer. Closing it stops the thread first, then drains the buffer. */
    @Bean(destroyMethod = "close")
    IngestPipeline ingestPipeline(EventSink sink, AnalyticsProperties properties) {
        return new IngestPipeline(sink, properties.writer().toConfig(), properties.writer().tick());
    }

    /** The writer exposed to controllers. Lifecycle is owned by {@link IngestPipeline}. */
    @Bean(destroyMethod = "")
    BatchingEventWriter batchingEventWriter(IngestPipeline pipeline) {
        return pipeline.writer();
    }

    /** Query side. */
    @Bean
    AnalyticsQueries analyticsQueries(JdbcTemplate jdbc, Clock clock) {
        return new ClickHouseAnalyticsRepository(jdbc, clock);
    }
}
