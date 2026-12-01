package com.anupam.clickhouse.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.anupam.clickhouse.query.Results.PercentileStats;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Checks time-window arithmetic, argument passing and row mapping with a recording JdbcTemplate. */
class ClickHouseAnalyticsRepositoryTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2024-05-10T13:45:00Z"), ZoneOffset.UTC);

    /** Records the query and returns rows produced by a supplied function. */
    private static final class RecordingJdbcTemplate extends JdbcTemplate {
        String sql;
        Object[] args;
        List<ResultSet> rows = new ArrayList<>();

        @Override
        public <T> List<T> query(String sql, RowMapper<T> rowMapper, Object... args) {
            this.sql = sql;
            this.args = args;
            List<T> out = new ArrayList<>();
            try {
                for (ResultSet row : rows) {
                    out.add(rowMapper.mapRow(row, out.size()));
                }
            } catch (java.sql.SQLException e) {
                throw new IllegalStateException(e);
            }
            return out;
        }
    }

    @Test
    void lookBackStartsAtMidnightUtcSoOneDayMeansToday() {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ClickHouseAnalyticsRepository repo = new ClickHouseAnalyticsRepository(jdbc, CLOCK);

        repo.dailySummary(1);
        assertThat(jdbc.args).containsExactly(Instant.parse("2024-05-10T00:00:00Z").getEpochSecond());

        repo.dailySummary(3);
        assertThat(jdbc.args).containsExactly(Instant.parse("2024-05-08T00:00:00Z").getEpochSecond());
    }

    @Test
    void passesTheEventTypeAndLimitAsArguments() {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ClickHouseAnalyticsRepository repo = new ClickHouseAnalyticsRepository(jdbc, CLOCK);

        repo.topN(Dimension.COUNTRY, Metric.REVENUE, 5, 2, "purchase");

        assertThat(jdbc.sql).contains("country AS dim_value").contains("ORDER BY total_revenue DESC");
        assertThat(jdbc.args).containsExactly(Instant.parse("2024-05-09T00:00:00Z").getEpochSecond(), "purchase", 5);
    }

    @Test
    void mapsTopRows() throws Exception {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ResultSet row = mock(ResultSet.class);
        when(row.getString("dim_value")).thenReturn("DE");
        when(row.getLong("event_count")).thenReturn(3L);
        when(row.getBigDecimal("total_revenue")).thenReturn(new BigDecimal("30.00"));
        when(row.getLong("unique_users")).thenReturn(2L);
        jdbc.rows.add(row);

        var result = new ClickHouseAnalyticsRepository(jdbc, CLOCK)
                .topN(Dimension.COUNTRY, Metric.EVENTS, 10, 7, null);

        assertThat(result).singleElement().satisfies(e -> {
            assertThat(e.key()).isEqualTo("DE");
            assertThat(e.events()).isEqualTo(3);
            assertThat(e.revenue()).isEqualByComparingTo("30.00");
            assertThat(e.uniqueUsers()).isEqualTo(2);
        });
    }

    @Test
    void percentilesOfNoRowsAreNullNotNaN() throws Exception {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ResultSet row = mock(ResultSet.class);
        when(row.getLong("event_count")).thenReturn(0L);
        when(row.getDouble("p50")).thenReturn(Double.NaN);
        jdbc.rows.add(row);

        PercentileStats stats = new ClickHouseAnalyticsRepository(jdbc, CLOCK).percentiles(7, "purchase");

        assertThat(stats.events()).isZero();
        assertThat(stats.p50()).isNull();
        assertThat(stats.max()).isNull();
    }

    @Test
    void percentilesMapNaNValuesToNullEvenWhenRowsExist() throws Exception {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ResultSet row = mock(ResultSet.class);
        when(row.getLong("event_count")).thenReturn(4L);
        when(row.getDouble("p50")).thenReturn(10.0);
        when(row.getDouble("p90")).thenReturn(Double.NaN);
        when(row.getDouble("p95")).thenReturn(12.0);
        when(row.getDouble("p99")).thenReturn(13.0);
        when(row.getDouble("min_amount")).thenReturn(1.0);
        when(row.getDouble("max_amount")).thenReturn(14.0);
        jdbc.rows.add(row);

        PercentileStats stats = new ClickHouseAnalyticsRepository(jdbc, CLOCK).percentiles(7, null);

        assertThat(stats.p50()).isEqualTo(10.0);
        assertThat(stats.p90()).isNull();
        assertThat(stats.max()).isEqualTo(14.0);
    }

    @Test
    void percentilesWithoutAnyRowReturnAnEmptyResult() {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        PercentileStats stats = new ClickHouseAnalyticsRepository(jdbc, CLOCK).percentiles(7, null);
        assertThat(stats.events()).isZero();
    }
}
