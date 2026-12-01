package com.anupam.clickhouse.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.clickhouse.event.ClickHouseEventSink;
import com.anupam.clickhouse.event.Event;
import com.anupam.clickhouse.ingest.BatchWriterConfig;
import com.anupam.clickhouse.ingest.BatchingEventWriter;
import com.anupam.clickhouse.query.ClickHouseAnalyticsRepository;
import com.anupam.clickhouse.query.Dimension;
import com.anupam.clickhouse.query.Interval;
import com.anupam.clickhouse.query.Metric;
import com.anupam.clickhouse.query.Results.PercentileStats;
import com.anupam.clickhouse.schema.SchemaInitializer;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.ClickHouseContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Runs the schema, the batch insert, both materialized views and every query against a real
 * ClickHouse server. Skipped automatically when Docker is unavailable.
 *
 * <p>The tests share one container and one table, so they run in a fixed order and later tests
 * build on the rows inserted by earlier ones.
 */
@Testcontainers(disabledWithoutDocker = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ClickHouseIntegrationTest {

    @Container
    static ClickHouseContainer clickhouse =
            new ClickHouseContainer(DockerImageName.parse("clickhouse/clickhouse-server:25.8"));

    static JdbcTemplate jdbc;
    static ClickHouseAnalyticsRepository repository;
    static final Instant NOW = Instant.now();

    @BeforeAll
    static void connect() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                clickhouse.getJdbcUrl(), clickhouse.getUsername(), clickhouse.getPassword());
        jdbc = new JdbcTemplate(ds);
        repository = new ClickHouseAnalyticsRepository(jdbc, Clock.systemUTC());
    }

    private static Event event(String type, long user, String country, String amount) {
        return new Event(UUID.randomUUID(), type, user, "sess-" + user, country, "web", new BigDecimal(amount),
                100, NOW);
    }

    private static void write(Event... events) {
        BatchWriterConfig config = BatchWriterConfig.defaults();
        BatchingEventWriter writer = new BatchingEventWriter(new ClickHouseEventSink(jdbc), config,
                System::nanoTime, () -> { }, batch -> { });
        for (Event e : events) {
            writer.offer(e);
        }
        assertThat(writer.drain()).as("events left unwritten").isZero();
    }

    @Test
    @Order(1)
    void schemaCanBeAppliedTwice() {
        SchemaInitializer initializer = new SchemaInitializer(jdbc);
        initializer.initialize();
        initializer.initialize();

        List<String> names = jdbc.queryForList(
                "SELECT name FROM system.tables WHERE database = currentDatabase() ORDER BY name", String.class);
        assertThat(names).contains("events", "events_daily_by_country", "events_daily_by_country_mv",
                "events_daily_agg", "events_daily_agg_mv");

        Long skipIndexes = jdbc.queryForObject(
                "SELECT count() FROM system.data_skipping_indices WHERE database = currentDatabase() AND table = 'events'",
                Long.class);
        assertThat(skipIndexes).isEqualTo(3);

        String ddl = jdbc.queryForObject(
                "SELECT create_table_query FROM system.tables WHERE database = currentDatabase() AND name = 'events'",
                String.class);
        assertThat(ddl).contains("PARTITION BY toYYYYMM(event_time)").contains("TTL event_time");
    }

    @Test
    @Order(2)
    void batchInsertStoresEveryRow() {
        write(
                event("purchase", 1, "DE", "10.00"),
                event("purchase", 1, "DE", "20.00"),
                event("purchase", 2, "DE", "30.00"),
                event("purchase", 3, "US", "5.00"),
                event("view", 4, "DE", "0.00"));

        assertThat(jdbc.queryForObject("SELECT count() FROM events", Long.class)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT sum(amount) FROM events", BigDecimal.class))
                .isEqualByComparingTo("65.00");
        assertThat(jdbc.queryForObject("SELECT uniqExact(event_id) FROM events", Long.class)).isEqualTo(5);
    }

    @Test
    @Order(3)
    void materializedViewsAreFilledOnInsert() {
        var summary = repository.dailySummary(1);
        assertThat(summary).singleElement().satisfies(d -> {
            assertThat(d.events()).isEqualTo(5);
            assertThat(d.revenue()).isEqualByComparingTo("65.00");
        });

        assertThat(repository.dailyUniqueUsers(1)).singleElement()
                .satisfies(d -> assertThat(d.uniqueUsers()).isEqualTo(4));
    }

    @Test
    @Order(4)
    void distinctUsersAreMergedNotSummedAcrossInserts() {
        // User 1 appears again in a second insert, which creates a second part in both targets.
        write(event("purchase", 1, "DE", "1.00"));

        assertThat(repository.dailySummary(1)).singleElement().satisfies(d -> {
            assertThat(d.events()).isEqualTo(6);
            assertThat(d.revenue()).isEqualByComparingTo("66.00");
        });
        assertThat(repository.dailyUniqueUsers(1)).singleElement()
                .satisfies(d -> assertThat(d.uniqueUsers()).as("users 1,2,3,4 - user 1 counted once").isEqualTo(4));
    }

    @Test
    @Order(5)
    void topNRanksByTheChosenMetric() {
        var byEvents = repository.topN(Dimension.COUNTRY, Metric.EVENTS, 10, 1, null);
        assertThat(byEvents).extracting("key").containsExactly("DE", "US");
        assertThat(byEvents.get(0).events()).isEqualTo(5);

        var revenue = repository.topN(Dimension.COUNTRY, Metric.REVENUE, 1, 1, "purchase");
        assertThat(revenue).singleElement().satisfies(e -> {
            assertThat(e.key()).isEqualTo("DE");
            assertThat(e.revenue()).isEqualByComparingTo("61.00");
            assertThat(e.uniqueUsers()).isEqualTo(2);
        });
    }

    @Test
    @Order(6)
    void timeBucketsCoverAllMatchingEvents() {
        var buckets = repository.timeBuckets(Interval.HOUR, 1, "purchase");
        assertThat(buckets.stream().mapToLong(b -> b.events()).sum()).isEqualTo(5);
        assertThat(buckets.stream().map(b -> b.revenue()).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("66.00");
    }

    @Test
    @Order(7)
    void windowFunctionAndQuantilesRun() {
        var trend = repository.dailyTrend(7, "purchase");
        assertThat(trend).singleElement().satisfies(p -> {
            assertThat(p.revenue()).isEqualByComparingTo("66.00");
            assertThat(p.rolling7dAvg()).isEqualTo(66.0);
        });

        PercentileStats stats = repository.percentiles(1, "purchase");
        assertThat(stats.events()).isEqualTo(5);
        assertThat(stats.min()).isEqualTo(1.0);
        assertThat(stats.max()).isEqualTo(30.0);
        assertThat(stats.p50()).isBetween(1.0, 30.0);
        assertThat(stats.p99()).isBetween(stats.p50(), 30.0);
    }

    @Test
    @Order(8)
    void percentilesOfNothingAreNull() {
        PercentileStats stats = repository.percentiles(1, "no-such-type");
        assertThat(stats.events()).isZero();
        assertThat(stats.p50()).isNull();
    }
}
