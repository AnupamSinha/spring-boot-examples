package com.anupam.clickhouse.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Whitelist and range checks. These are what stand between request parameters and SQL text. */
class QueryValidatorTest {

    @Test
    void acceptsWhitelistedDimensionsIgnoringCase() {
        assertThat(Dimension.parse("country")).isEqualTo(Dimension.COUNTRY);
        assertThat(Dimension.parse(" Device ")).isEqualTo(Dimension.DEVICE);
        assertThat(Dimension.parse("EVENT_TYPE").column()).isEqualTo("event_type");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "", "user_id", "amount", "*", "1",
            "country; DROP TABLE events",
            "country--",
            "country, user_id",
            "country) UNION ALL SELECT password FROM system.users --",
            "country /* x */",
            "countr\u0079\u0000",
            "(SELECT 1)",
            "event_time",
    })
    void rejectsEveryDimensionOutsideTheWhitelist(String value) {
        assertThatThrownBy(() -> Dimension.parse(value)).isInstanceOf(InvalidQueryException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "amount", "revenue DESC; DROP TABLE events", "1", "count()", "sum(amount)"})
    void rejectsEveryMetricOutsideTheWhitelist(String value) {
        assertThatThrownBy(() -> Metric.parse(value)).isInstanceOf(InvalidQueryException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "week", "second", "hour); DROP TABLE events; --", "toStartOfHour(event_time)"})
    void rejectsEveryIntervalOutsideTheWhitelist(String value) {
        assertThatThrownBy(() -> Interval.parse(value)).isInstanceOf(InvalidQueryException.class);
    }

    @Test
    void metricAndIntervalMapToFixedFragments() {
        assertThat(Metric.parse("revenue").alias()).isEqualTo("total_revenue");
        assertThat(Metric.parse("unique_users").alias()).isEqualTo("unique_users");
        assertThat(Interval.parse("hour").bucketExpression()).isEqualTo("toStartOfHour(event_time)");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "purchase' OR '1'='1",
            "purchase; DROP TABLE events",
            "purchase/*x*/",
            "a b",
            "purchase\n",
            "x\u0000y",
            "${jndi:ldap://x}",
    })
    void rejectsEventTypesWithUnexpectedCharacters(String value) {
        assertThatThrownBy(() -> QueryValidator.eventType(value)).isInstanceOf(InvalidQueryException.class);
    }

    @Test
    void rejectsEventTypesThatAreTooLong() {
        assertThatThrownBy(() -> QueryValidator.eventType("a".repeat(65))).isInstanceOf(InvalidQueryException.class);
        assertThat(QueryValidator.eventType("a".repeat(64))).hasSize(64);
    }

    @Test
    void acceptsNormalEventTypesAndTreatsBlankAsAbsent() {
        assertThat(QueryValidator.eventType("purchase")).isEqualTo("purchase");
        assertThat(QueryValidator.eventType("page.view-2_x")).isEqualTo("page.view-2_x");
        assertThat(QueryValidator.eventType(null)).isNull();
        assertThat(QueryValidator.eventType("  ")).isNull();
    }

    @Test
    void enforcesDayAndLimitBounds() {
        assertThat(QueryValidator.days(1)).isEqualTo(1);
        assertThat(QueryValidator.days(365)).isEqualTo(365);
        assertThatThrownBy(() -> QueryValidator.days(0)).isInstanceOf(InvalidQueryException.class);
        assertThatThrownBy(() -> QueryValidator.days(366)).isInstanceOf(InvalidQueryException.class);
        assertThatThrownBy(() -> QueryValidator.days(-5)).isInstanceOf(InvalidQueryException.class);
        assertThat(QueryValidator.limit(100)).isEqualTo(100);
        assertThatThrownBy(() -> QueryValidator.limit(0)).isInstanceOf(InvalidQueryException.class);
        assertThatThrownBy(() -> QueryValidator.limit(101)).isInstanceOf(InvalidQueryException.class);
        assertThatThrownBy(() -> QueryValidator.days(3, 2)).isInstanceOf(InvalidQueryException.class);
    }

    @Test
    void shorterLookBackLimitsApplyToFineGrainedIntervals() {
        assertThat(Interval.MINUTE.maxDays()).isLessThan(Interval.HOUR.maxDays());
        assertThat(Interval.HOUR.maxDays()).isLessThan(Interval.DAY.maxDays());
    }
}
