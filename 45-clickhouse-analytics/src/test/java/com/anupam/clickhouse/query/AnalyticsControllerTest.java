package com.anupam.clickhouse.query;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.clickhouse.query.Results.DailySummary;
import com.anupam.clickhouse.query.Results.DailyTrendPoint;
import com.anupam.clickhouse.query.Results.DailyUniqueUsers;
import com.anupam.clickhouse.query.Results.PercentileStats;
import com.anupam.clickhouse.query.Results.TimeBucket;
import com.anupam.clickhouse.query.Results.TopEntry;
import com.anupam.clickhouse.web.ApiExceptionHandler;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** MockMvc tests of the read API with a mocked repository. */
@WebMvcTest(AnalyticsController.class)
@Import(ApiExceptionHandler.class)
class AnalyticsControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean AnalyticsQueries queries;

    @Test
    void timeSeriesUsesDefaultsAndReturnsBuckets() throws Exception {
        when(queries.timeBuckets(Interval.HOUR, 1, null)).thenReturn(List.of(
                new TimeBucket(Instant.parse("2024-05-10T10:00:00Z"), 5, new BigDecimal("50.00"))));

        mvc.perform(get("/api/analytics/timeseries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].events").value(5))
                .andExpect(jsonPath("$[0].revenue").value(50.00));
    }

    @Test
    void timeSeriesPassesWhitelistedParameters() throws Exception {
        when(queries.timeBuckets(Interval.DAY, 30, "purchase")).thenReturn(List.of());

        mvc.perform(get("/api/analytics/timeseries")
                        .param("interval", "DAY").param("days", "30").param("eventType", "purchase"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void minuteBucketsAreLimitedToAShortLookBack() throws Exception {
        mvc.perform(get("/api/analytics/timeseries").param("interval", "minute").param("days", "3"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("days must be between 1 and 2"));
        verifyNoInteractions(queries);
    }

    @Test
    void topReturnsEntries() throws Exception {
        when(queries.topN(Dimension.COUNTRY, Metric.REVENUE, 3, 30, null)).thenReturn(List.of(
                new TopEntry("DE", 10, new BigDecimal("99.90"), 4)));

        mvc.perform(get("/api/analytics/top").param("dimension", "country").param("limit", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("DE"))
                .andExpect(jsonPath("$[0].uniqueUsers").value(4));
    }

    @Test
    void topRejectsAColumnThatIsNotWhitelisted() throws Exception {
        mvc.perform(get("/api/analytics/top").param("dimension", "user_id"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/analytics/top").param("dimension", "country; DROP TABLE events"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/analytics/top").param("dimension", "country").param("metric", "sum(amount)"))
                .andExpect(status().isBadRequest());
        verify(queries, never()).topN(any(), any(), anyInt(), anyInt(), any());
    }

    @Test
    void topRequiresADimension() throws Exception {
        mvc.perform(get("/api/analytics/top")).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsInjectionInTheEventTypeFilter() throws Exception {
        mvc.perform(get("/api/analytics/percentiles").param("eventType", "purchase' OR '1'='1"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(queries);
    }

    @Test
    void rejectsOutOfRangeAndNonNumericNumbers() throws Exception {
        mvc.perform(get("/api/analytics/top").param("dimension", "country").param("limit", "1000"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/analytics/daily-trend").param("days", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/analytics/daily-trend").param("days", "abc")).andExpect(status().isBadRequest());
        verifyNoInteractions(queries);
    }

    @Test
    void dailyTrendDefaultsToPurchaseEvents() throws Exception {
        when(queries.dailyTrend(30, "purchase")).thenReturn(List.of(
                new DailyTrendPoint(LocalDate.parse("2024-05-10"), new BigDecimal("10.00"), 8.5)));

        mvc.perform(get("/api/analytics/daily-trend"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].day").value("2024-05-10"))
                .andExpect(jsonPath("$[0].rolling7dAvg").value(8.5));
    }

    @Test
    void percentilesReturnNullsWhenThereIsNoData() throws Exception {
        when(queries.percentiles(eq(7), eq("purchase")))
                .thenReturn(new PercentileStats(0, null, null, null, null, null, null));

        mvc.perform(get("/api/analytics/percentiles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events").value(0))
                .andExpect(jsonPath("$.p50").isEmpty());
    }

    @Test
    void materializedViewEndpointsDelegate() throws Exception {
        when(queries.dailySummary(30)).thenReturn(List.of(new DailySummary(LocalDate.parse("2024-05-10"), 7,
                new BigDecimal("70.00"))));
        when(queries.dailyUniqueUsers(10)).thenReturn(List.of(new DailyUniqueUsers(LocalDate.parse("2024-05-10"), 3)));

        mvc.perform(get("/api/analytics/daily-summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].events").value(7));
        mvc.perform(get("/api/analytics/daily-unique-users").param("days", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].uniqueUsers").value(3));
        verify(queries).dailySummary(30);
        verify(queries, never()).timeBuckets(any(), anyInt(), isNull());
    }
}
