package com.anupam.clickhouse.query;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Checks the shape of the generated SQL without a database. This does not prove ClickHouse accepts
 * the statements; the Testcontainers test does that when Docker is available.
 */
class AnalyticsSqlTest {

    private static final Instant SINCE = Instant.parse("2024-05-08T00:00:00Z");

    private static long placeholders(String sql) {
        return sql.chars().filter(c -> c == '?').count();
    }

    private static List<SqlQuery> allQueries(String eventType) {
        List<SqlQuery> all = new ArrayList<>();
        for (Interval i : Interval.values()) {
            all.add(AnalyticsSql.timeBuckets(i, SINCE, eventType));
        }
        for (Dimension d : Dimension.values()) {
            for (Metric m : Metric.values()) {
                all.add(AnalyticsSql.topN(d, m, 10, SINCE, eventType));
            }
        }
        all.add(AnalyticsSql.dailyTrend(SINCE, eventType));
        all.add(AnalyticsSql.percentiles(SINCE, eventType));
        all.add(AnalyticsSql.dailySummary(SINCE));
        all.add(AnalyticsSql.dailyUniqueUsers(SINCE));
        return all;
    }

    @Test
    void everyPlaceholderHasExactlyOneArgument() {
        for (String eventType : new String[] {null, "purchase"}) {
            for (SqlQuery q : allQueries(eventType)) {
                assertThat(placeholders(q.sql())).as(q.sql()).isEqualTo(q.args().size());
            }
        }
    }

    @Test
    void valuesNeverAppearInTheSqlText() {
        String hostile = "purchase' OR '1'='1";
        for (SqlQuery q : allQueries(hostile)) {
            assertThat(q.sql()).doesNotContain("OR '1'").doesNotContain(hostile);
        }
        SqlQuery q = AnalyticsSql.topN(Dimension.COUNTRY, Metric.REVENUE, 7, SINCE, hostile);
        assertThat(q.args()).containsExactly(SINCE.getEpochSecond(), hostile, 7);
    }

    @Test
    void statementsAreSingleStatements() {
        for (SqlQuery q : allQueries("purchase")) {
            assertThat(q.sql()).doesNotContain(";").doesNotContain("--").doesNotContain("/*");
        }
    }

    @Test
    void identifiersCanOnlyComeFromTheWhitelists() {
        SqlQuery q = AnalyticsSql.topN(Dimension.DEVICE, Metric.UNIQUE_USERS, 5, SINCE, null);
        assertThat(q.sql())
                .contains("device AS dim_value")
                .contains("ORDER BY unique_users DESC, dim_value ASC")
                .contains("LIMIT ?");
        assertThat(q.args()).containsExactly(SINCE.getEpochSecond(), 5);

        SqlQuery bucket = AnalyticsSql.timeBuckets(Interval.DAY, SINCE, null);
        assertThat(bucket.sql()).contains("toStartOfDay(event_time) AS bucket");
    }

    @Test
    void eventTypeFilterIsOptional() {
        assertThat(AnalyticsSql.dailyTrend(SINCE, null).sql()).doesNotContain("event_type");
        SqlQuery filtered = AnalyticsSql.dailyTrend(SINCE, "purchase");
        assertThat(filtered.sql()).contains("AND event_type = ?");
        assertThat(filtered.args()).containsExactly(SINCE.getEpochSecond(), "purchase");
    }

    @Test
    void cutoffIsSentAsEpochSecondsAndConvertedInUtc() {
        SqlQuery q = AnalyticsSql.timeBuckets(Interval.HOUR, SINCE, null);
        assertThat(q.sql()).contains("event_time >= toDateTime(?, 'UTC')");
        assertThat(q.args()).containsExactly(1_715_126_400L);
    }

    @Test
    void windowFunctionQueryAggregatesInASubqueryFirst() {
        String sql = AnalyticsSql.dailyTrend(SINCE, "purchase").sql();
        assertThat(sql).contains("OVER (ORDER BY day ROWS BETWEEN 6 PRECEDING AND CURRENT ROW)");
        assertThat(sql.indexOf("GROUP BY day")).isGreaterThan(sql.indexOf("FROM\n("));
    }

    @Test
    void percentilesUseQuantileFunctions() {
        String sql = AnalyticsSql.percentiles(SINCE, null).sql();
        assertThat(sql).contains("quantile(0.50)(toFloat64(amount))").contains("quantile(0.99)(toFloat64(amount))");
    }

    @Test
    void materializedViewTargetsAreReadWithMatchingCombinators() {
        assertThat(AnalyticsSql.dailyUniqueUsers(SINCE).sql())
                .contains("uniqMerge(unique_users)")
                .contains("FROM events_daily_agg")
                .contains("GROUP BY day");
        assertThat(AnalyticsSql.dailySummary(SINCE).sql())
                .contains("sum(event_count)")
                .contains("sum(total_revenue)")
                .contains("FROM events_daily_by_country")
                .contains("GROUP BY day");
    }
}
