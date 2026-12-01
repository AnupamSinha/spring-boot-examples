package com.anupam.clickhouse.query;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Result row types returned by {@link AnalyticsQueries}. */
public final class Results {

    private Results() {
    }

    /**
     * One time bucket.
     *
     * @param bucket  start of the bucket, UTC
     * @param events  events in the bucket
     * @param revenue sum of amount in the bucket
     */
    public record TimeBucket(Instant bucket, long events, BigDecimal revenue) {
    }

    /**
     * One group of a top-N query.
     *
     * @param key         value of the grouped column
     * @param events      number of events
     * @param revenue     sum of amount
     * @param uniqueUsers approximate number of distinct users
     */
    public record TopEntry(String key, long events, BigDecimal revenue, long uniqueUsers) {
    }

    /**
     * One day of the revenue trend.
     *
     * @param day          calendar day, UTC
     * @param revenue      revenue of that day
     * @param rolling7dAvg average of the current and previous six rows
     */
    public record DailyTrendPoint(LocalDate day, BigDecimal revenue, Double rolling7dAvg) {
    }

    /**
     * Approximate amount percentiles. Percentile fields are {@code null} when no rows matched.
     *
     * @param events number of events considered
     * @param p50    median
     * @param p90    90th percentile
     * @param p95    95th percentile
     * @param p99    99th percentile
     * @param min    smallest amount
     * @param max    largest amount
     */
    public record PercentileStats(long events, Double p50, Double p90, Double p95, Double p99, Double min,
                                  Double max) {
    }

    /**
     * One day from the SummingMergeTree target table.
     *
     * @param day     calendar day, UTC
     * @param events  number of events
     * @param revenue sum of amount
     */
    public record DailySummary(LocalDate day, long events, BigDecimal revenue) {
    }

    /**
     * One day from the AggregatingMergeTree target table.
     *
     * @param day         calendar day, UTC
     * @param uniqueUsers approximate distinct users across all countries
     */
    public record DailyUniqueUsers(LocalDate day, long uniqueUsers) {
    }
}
