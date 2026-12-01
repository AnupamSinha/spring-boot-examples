package com.anupam.clickhouse.query;

import com.anupam.clickhouse.query.Results.DailySummary;
import com.anupam.clickhouse.query.Results.DailyTrendPoint;
import com.anupam.clickhouse.query.Results.DailyUniqueUsers;
import com.anupam.clickhouse.query.Results.PercentileStats;
import com.anupam.clickhouse.query.Results.TimeBucket;
import com.anupam.clickhouse.query.Results.TopEntry;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read endpoints. Every parameter goes through {@link QueryValidator} or a whitelisting enum
 * before it reaches {@link AnalyticsQueries}.
 */
@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsQueries queries;

    /** Creates the controller. */
    public AnalyticsController(AnalyticsQueries queries) {
        this.queries = queries;
    }

    /** Events and revenue per minute, hour or day. */
    @GetMapping("/timeseries")
    public List<TimeBucket> timeSeries(
            @RequestParam(defaultValue = "hour") String interval,
            @RequestParam(defaultValue = "1") int days,
            @RequestParam(required = false) String eventType) {
        Interval parsed = Interval.parse(interval);
        return queries.timeBuckets(parsed, QueryValidator.days(days, parsed.maxDays()),
                QueryValidator.eventType(eventType));
    }

    /** Top-N groups of a whitelisted dimension, ranked by a whitelisted metric. */
    @GetMapping("/top")
    public List<TopEntry> top(
            @RequestParam String dimension,
            @RequestParam(defaultValue = "revenue") String metric,
            @RequestParam(defaultValue = "10") int limit,
            @RequestParam(defaultValue = "30") int days,
            @RequestParam(required = false) String eventType) {
        return queries.topN(Dimension.parse(dimension), Metric.parse(metric), QueryValidator.limit(limit),
                QueryValidator.days(days), QueryValidator.eventType(eventType));
    }

    /** Daily revenue with a rolling average computed by a window function. */
    @GetMapping("/daily-trend")
    public List<DailyTrendPoint> dailyTrend(
            @RequestParam(defaultValue = "30") int days,
            @RequestParam(defaultValue = "purchase") String eventType) {
        return queries.dailyTrend(QueryValidator.days(days), QueryValidator.eventType(eventType));
    }

    /** Approximate amount percentiles. */
    @GetMapping("/percentiles")
    public PercentileStats percentiles(
            @RequestParam(defaultValue = "7") int days,
            @RequestParam(defaultValue = "purchase") String eventType) {
        return queries.percentiles(QueryValidator.days(days), QueryValidator.eventType(eventType));
    }

    /** Daily totals from the SummingMergeTree materialized view target. */
    @GetMapping("/daily-summary")
    public List<DailySummary> dailySummary(@RequestParam(defaultValue = "30") int days) {
        return queries.dailySummary(QueryValidator.days(days));
    }

    /** Daily distinct users from the AggregatingMergeTree materialized view target. */
    @GetMapping("/daily-unique-users")
    public List<DailyUniqueUsers> dailyUniqueUsers(@RequestParam(defaultValue = "30") int days) {
        return queries.dailyUniqueUsers(QueryValidator.days(days));
    }
}
