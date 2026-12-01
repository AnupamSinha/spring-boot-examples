package com.anupam.clickhouse.query;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the analytics SQL. Pure functions, so the statements can be tested without a database.
 *
 * <p>Rules followed by every statement:
 * <ul>
 *   <li>Values (cutoff time, event type, limit) are {@code ?} parameters.</li>
 *   <li>Identifiers come only from {@link Dimension}, {@link Metric} and {@link Interval}.</li>
 *   <li>The cutoff is sent as epoch seconds and converted with {@code toDateTime(?, 'UTC')}, so it
 *       does not depend on the JVM or server time zone.</li>
 * </ul>
 */
public final class AnalyticsSql {

    private static final String SINCE = "toDateTime(?, 'UTC')";

    private AnalyticsSql() {
    }

    /** Event counts and revenue per time bucket. */
    public static SqlQuery timeBuckets(Interval interval, Instant since, String eventType) {
        List<Object> args = new ArrayList<>();
        String sql = """
                SELECT %s AS bucket,
                       count()     AS event_count,
                       sum(amount) AS total_revenue
                FROM events
                WHERE event_time >= %s%s
                GROUP BY bucket
                ORDER BY bucket
                """.formatted(interval.bucketExpression(), SINCE, eventTypeFilter(since, eventType, args));
        return new SqlQuery(sql, args);
    }

    /** Top groups of one dimension, ranked by one metric. */
    public static SqlQuery topN(Dimension dimension, Metric metric, int limit, Instant since, String eventType) {
        List<Object> args = new ArrayList<>();
        String filter = eventTypeFilter(since, eventType, args);
        args.add(limit);
        String sql = """
                SELECT %1$s AS dim_value,
                       count()          AS event_count,
                       sum(amount)      AS total_revenue,
                       uniq(user_id)    AS unique_users
                FROM events
                WHERE event_time >= %2$s%3$s
                GROUP BY dim_value
                ORDER BY %4$s DESC, dim_value ASC
                LIMIT ?
                """.formatted(dimension.column(), SINCE, filter, metric.alias());
        return new SqlQuery(sql, args);
    }

    /**
     * Daily revenue with a rolling average over the current and previous six <em>rows</em>. The window
     * is row based, so days without events are not counted as zero.
     */
    public static SqlQuery dailyTrend(Instant since, String eventType) {
        List<Object> args = new ArrayList<>();
        String sql = """
                SELECT day,
                       daily_revenue,
                       avg(daily_revenue) OVER (ORDER BY day ROWS BETWEEN 6 PRECEDING AND CURRENT ROW) AS rolling_7d_avg
                FROM
                (
                    SELECT toDate(event_time) AS day,
                           sum(amount)        AS daily_revenue
                    FROM events
                    WHERE event_time >= %s%s
                    GROUP BY day
                )
                ORDER BY day
                """.formatted(SINCE, eventTypeFilter(since, eventType, args));
        return new SqlQuery(sql, args);
    }

    /**
     * Approximate percentiles of {@code amount}. {@code quantile} uses reservoir sampling, so its result
     * is approximate and can differ between runs on large inputs.
     */
    public static SqlQuery percentiles(Instant since, String eventType) {
        List<Object> args = new ArrayList<>();
        String sql = """
                SELECT count()                              AS event_count,
                       quantile(0.50)(toFloat64(amount))    AS p50,
                       quantile(0.90)(toFloat64(amount))    AS p90,
                       quantile(0.95)(toFloat64(amount))    AS p95,
                       quantile(0.99)(toFloat64(amount))    AS p99,
                       min(toFloat64(amount))               AS min_amount,
                       max(toFloat64(amount))               AS max_amount
                FROM events
                WHERE event_time >= %s%s
                """.formatted(SINCE, eventTypeFilter(since, eventType, args));
        return new SqlQuery(sql, args);
    }

    /** Daily event count and revenue read from the SummingMergeTree target table. */
    public static SqlQuery dailySummary(Instant since) {
        String sql = """
                SELECT day,
                       sum(event_count)   AS event_count,
                       sum(total_revenue) AS total_revenue
                FROM events_daily_by_country
                WHERE day >= toDate(%s)
                GROUP BY day
                ORDER BY day
                """.formatted(SINCE);
        return new SqlQuery(sql, List.of(since.getEpochSecond()));
    }

    /** Daily distinct users read from the AggregatingMergeTree target table with {@code uniqMerge}. */
    public static SqlQuery dailyUniqueUsers(Instant since) {
        String sql = """
                SELECT day,
                       uniqMerge(unique_users) AS unique_users
                FROM events_daily_agg
                WHERE day >= toDate(%s)
                GROUP BY day
                ORDER BY day
                """.formatted(SINCE);
        return new SqlQuery(sql, List.of(since.getEpochSecond()));
    }

    /**
     * Adds the cutoff (first) and the optional event type to {@code args} and returns the SQL
     * fragment for the optional filter.
     */
    private static String eventTypeFilter(Instant since, String eventType, List<Object> args) {
        args.add(since.getEpochSecond());
        if (eventType == null) {
            return "";
        }
        args.add(eventType);
        return "\n  AND event_type = ?";
    }
}
