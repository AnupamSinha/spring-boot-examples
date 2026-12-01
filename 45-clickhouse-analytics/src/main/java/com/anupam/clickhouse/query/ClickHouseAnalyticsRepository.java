package com.anupam.clickhouse.query;

import com.anupam.clickhouse.query.Results.DailySummary;
import com.anupam.clickhouse.query.Results.DailyTrendPoint;
import com.anupam.clickhouse.query.Results.DailyUniqueUsers;
import com.anupam.clickhouse.query.Results.PercentileStats;
import com.anupam.clickhouse.query.Results.TimeBucket;
import com.anupam.clickhouse.query.Results.TopEntry;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** {@link AnalyticsQueries} on ClickHouse through {@link JdbcTemplate}. SQL comes from {@link AnalyticsSql}. */
public class ClickHouseAnalyticsRepository implements AnalyticsQueries {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    /** Creates a repository that reads "now" from the given clock. */
    public ClickHouseAnalyticsRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public List<TimeBucket> timeBuckets(Interval interval, int days, String eventType) {
        return run(AnalyticsSql.timeBuckets(interval, since(days), eventType), (rs, n) -> new TimeBucket(
                utc(rs, "bucket").toInstant(ZoneOffset.UTC),
                rs.getLong("event_count"),
                rs.getBigDecimal("total_revenue")));
    }

    @Override
    public List<TopEntry> topN(Dimension dimension, Metric metric, int limit, int days, String eventType) {
        return run(AnalyticsSql.topN(dimension, metric, limit, since(days), eventType), (rs, n) -> new TopEntry(
                rs.getString("dim_value"),
                rs.getLong("event_count"),
                rs.getBigDecimal("total_revenue"),
                rs.getLong("unique_users")));
    }

    @Override
    public List<DailyTrendPoint> dailyTrend(int days, String eventType) {
        return run(AnalyticsSql.dailyTrend(since(days), eventType), (rs, n) -> new DailyTrendPoint(
                rs.getObject("day", LocalDate.class),
                rs.getBigDecimal("daily_revenue"),
                nullIfNaN(rs.getDouble("rolling_7d_avg"))));
    }

    @Override
    public PercentileStats percentiles(int days, String eventType) {
        List<PercentileStats> rows = run(AnalyticsSql.percentiles(since(days), eventType), (rs, n) -> {
            long events = rs.getLong("event_count");
            if (events == 0) {
                return new PercentileStats(0, null, null, null, null, null, null);
            }
            return new PercentileStats(events,
                    nullIfNaN(rs.getDouble("p50")), nullIfNaN(rs.getDouble("p90")),
                    nullIfNaN(rs.getDouble("p95")), nullIfNaN(rs.getDouble("p99")),
                    nullIfNaN(rs.getDouble("min_amount")), nullIfNaN(rs.getDouble("max_amount")));
        });
        return rows.isEmpty() ? new PercentileStats(0, null, null, null, null, null, null) : rows.get(0);
    }

    @Override
    public List<DailySummary> dailySummary(int days) {
        return run(AnalyticsSql.dailySummary(since(days)), (rs, n) -> new DailySummary(
                rs.getObject("day", LocalDate.class),
                rs.getLong("event_count"),
                rs.getBigDecimal("total_revenue")));
    }

    @Override
    public List<DailyUniqueUsers> dailyUniqueUsers(int days) {
        return run(AnalyticsSql.dailyUniqueUsers(since(days)), (rs, n) -> new DailyUniqueUsers(
                rs.getObject("day", LocalDate.class),
                rs.getLong("unique_users")));
    }

    /** Start of the UTC day {@code days - 1} days ago, so {@code days = 1} means "today". */
    private Instant since(int days) {
        return clock.instant().truncatedTo(ChronoUnit.DAYS).minus(days - 1L, ChronoUnit.DAYS);
    }

    private <T> List<T> run(SqlQuery query, RowMapper<T> mapper) {
        return jdbc.query(query.sql(), mapper, query.args().toArray());
    }

    private static LocalDateTime utc(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, LocalDateTime.class);
    }

    private static Double nullIfNaN(double value) {
        return Double.isNaN(value) || Double.isInfinite(value) ? null : value;
    }
}
