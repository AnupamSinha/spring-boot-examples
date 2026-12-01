package com.anupam.clickhouse.query;

import com.anupam.clickhouse.query.Results.DailySummary;
import com.anupam.clickhouse.query.Results.DailyTrendPoint;
import com.anupam.clickhouse.query.Results.DailyUniqueUsers;
import com.anupam.clickhouse.query.Results.PercentileStats;
import com.anupam.clickhouse.query.Results.TimeBucket;
import com.anupam.clickhouse.query.Results.TopEntry;
import java.util.List;

/**
 * Read side of the example. Arguments are already validated by {@link QueryValidator} and the
 * whitelisting enums. The controller depends on this interface so it can be tested with a mock.
 * {@code days} counts calendar days in UTC, including today.
 */
public interface AnalyticsQueries {

    /** Events and revenue per time bucket; {@code eventType} may be {@code null}. */
    List<TimeBucket> timeBuckets(Interval interval, int days, String eventType);

    /** Top groups of {@code dimension} ranked by {@code metric}; {@code eventType} may be {@code null}. */
    List<TopEntry> topN(Dimension dimension, Metric metric, int limit, int days, String eventType);

    /** Daily revenue with a rolling average; {@code eventType} may be {@code null}. */
    List<DailyTrendPoint> dailyTrend(int days, String eventType);

    /** Approximate amount percentiles; {@code eventType} may be {@code null}. */
    PercentileStats percentiles(int days, String eventType);

    /** Daily totals from the SummingMergeTree table. */
    List<DailySummary> dailySummary(int days);

    /** Daily distinct users from the AggregatingMergeTree table. */
    List<DailyUniqueUsers> dailyUniqueUsers(int days);
}
