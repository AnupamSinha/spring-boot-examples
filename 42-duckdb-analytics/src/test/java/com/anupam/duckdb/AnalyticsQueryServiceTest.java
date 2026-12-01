package com.anupam.duckdb;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import com.anupam.duckdb.query.AnalyticsQueryService;
import com.anupam.duckdb.query.AnalyticsQueryService.DailyRevenue;
import com.anupam.duckdb.query.AnalyticsQueryService.GroupPercentiles;
import com.anupam.duckdb.query.AnalyticsQueryService.GroupRevenue;
import com.anupam.duckdb.query.AnalyticsQueryService.PivotTable;
import com.anupam.duckdb.query.AnalyticsQueryService.TopOrder;
import com.anupam.duckdb.query.Dimension;
import com.anupam.duckdb.query.InvalidRequestException;
import com.anupam.duckdb.query.SortField;
import com.anupam.duckdb.query.Source;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Every analytical query against exact aggregates computed independently in Java. Each test runs
 * for both the Parquet and the CSV file.
 */
class AnalyticsQueryServiceTest extends AbstractDuckDbTest {

    @Autowired
    private AnalyticsQueryService queries;

    @ParameterizedTest
    @EnumSource(Source.class)
    void shouldGroupRevenueByCountry(Source source) {
        List<GroupRevenue> rows = queries.revenueBy(source, Dimension.COUNTRY, SortField.KEY, "ASC", 100);

        Map<String, Long> revenue = REF.revenueBy(Reference.Order::country);
        Map<String, Long> counts = REF.countBy(Reference.Order::country);
        assertThat(rows).extracting(GroupRevenue::key).containsExactly("BR", "DE", "IN", "JP", "US");
        for (GroupRevenue row : rows) {
            assertThat(row.revenueCents()).isEqualTo(revenue.get(row.key()));
            assertThat(row.orders()).isEqualTo(counts.get(row.key()));
            assertThat(row.avgOrderCents()).isCloseTo((double) revenue.get(row.key()) / counts.get(row.key()),
                    within(1e-6));
        }
        assertThat(rows.stream().mapToLong(GroupRevenue::revenueCents).sum()).isEqualTo(REF.totalRevenue());
        assertThat(rows.stream().mapToLong(GroupRevenue::orders).sum()).isEqualTo(ROWS);
    }

    @ParameterizedTest
    @EnumSource(Source.class)
    void shouldGroupRevenueByCategoryAndCustomer(Source source) {
        List<GroupRevenue> categories = queries.revenueBy(source, Dimension.CATEGORY, SortField.KEY, "ASC", 100);
        assertThat(categories).extracting(GroupRevenue::key).containsExactly("books", "games", "music", "tools");
        Map<String, Long> byCategory = REF.revenueBy(Reference.Order::category);
        categories.forEach(c -> assertThat(c.revenueCents()).isEqualTo(byCategory.get(c.key())));

        List<GroupRevenue> customers = queries.revenueBy(source, Dimension.CUSTOMER, SortField.KEY, "ASC", 1000);
        assertThat(customers).hasSize(50);
        Map<String, Long> byCustomer = REF.revenueBy(o -> Long.toString(o.customerId()));
        customers.forEach(c -> assertThat(c.revenueCents()).isEqualTo(byCustomer.get(c.key())));
    }

    @Test
    void shouldSortAndLimitWithWhitelistedColumns() {
        List<GroupRevenue> top = queries.revenueBy(Source.PARQUET, Dimension.COUNTRY, SortField.REVENUE, "DESC", 2);

        Map<String, Long> revenue = REF.revenueBy(Reference.Order::country);
        List<String> expected = revenue.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .limit(2).map(Map.Entry::getKey).toList();
        assertThat(top).extracting(GroupRevenue::key).containsExactlyElementsOf(expected);

        List<GroupRevenue> ascending = queries.revenueBy(Source.PARQUET, Dimension.COUNTRY, SortField.ORDERS, "ASC", 100);
        assertThat(ascending).hasSize(5);
        assertThat(ascending).extracting(GroupRevenue::orders).isSorted();
    }

    @ParameterizedTest
    @EnumSource(Source.class)
    void shouldComputeDailyRevenueWithRolling7DayAverage(Source source) {
        LocalDate from = LocalDate.of(2024, 1, 1);
        LocalDate to = LocalDate.of(2024, 12, 31);
        List<DailyRevenue> rows = queries.dailyRevenue(source, from, to);

        TreeMap<LocalDate, Long> expected = REF.dailyRevenue(from, to);
        assertThat(rows).hasSize(90);
        assertThat(rows).extracting(DailyRevenue::day).containsExactlyElementsOf(expected.keySet());
        assertThat(rows).extracting(DailyRevenue::revenueCents).containsExactlyElementsOf(expected.values());
        double[] rolling = Reference.rolling7(new ArrayList<>(expected.values()));
        for (int i = 0; i < rows.size(); i++) {
            assertThat(rows.get(i).rolling7dAvg()).isCloseTo(rolling[i], within(1e-6));
        }
    }

    @Test
    void shouldRestrictDailyRevenueToTheRequestedRange() {
        LocalDate from = LocalDate.of(2024, 2, 1);
        LocalDate to = LocalDate.of(2024, 2, 10);
        List<DailyRevenue> rows = queries.dailyRevenue(Source.PARQUET, from, to);

        TreeMap<LocalDate, Long> expected = REF.dailyRevenue(from, to);
        assertThat(rows).hasSize(10);
        assertThat(rows).extracting(DailyRevenue::revenueCents).containsExactlyElementsOf(expected.values());
        double[] rolling = Reference.rolling7(new ArrayList<>(expected.values()));
        assertThat(rows.get(9).rolling7dAvg()).isCloseTo(rolling[9], within(1e-6));
    }

    @Test
    void shouldRejectInvertedDateRange() {
        assertThatThrownBy(() -> queries.dailyRevenue(Source.PARQUET, LocalDate.of(2024, 3, 1), LocalDate.of(2024, 2, 1)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @ParameterizedTest
    @EnumSource(Source.class)
    void shouldReturnTopNOrdersPerGroup(Source source) {
        List<TopOrder> rows = queries.topOrdersPerGroup(source, Dimension.COUNTRY, 3);

        Map<String, List<Reference.Order>> expected = REF.topPerGroup(Reference.Order::country, 3);
        assertThat(rows).hasSize(15);
        List<TopOrder> actualInOrder = new ArrayList<>(rows);
        int index = 0;
        for (Map.Entry<String, List<Reference.Order>> group : expected.entrySet()) {
            int rank = 1;
            for (Reference.Order order : group.getValue()) {
                TopOrder actual = actualInOrder.get(index++);
                assertThat(actual.group()).isEqualTo(group.getKey());
                assertThat(actual.rank()).isEqualTo(rank++);
                assertThat(actual.orderId()).isEqualTo(order.id());
                assertThat(actual.amountCents()).isEqualTo(order.amountCents());
                assertThat(actual.customerId()).isEqualTo(order.customerId());
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Source.class)
    void shouldComputePercentilesPerGroup(Source source) {
        List<GroupPercentiles> rows = queries.percentiles(source, Dimension.CATEGORY);

        assertThat(rows).extracting(GroupPercentiles::key).containsExactly("books", "games", "music", "tools");
        Function<Reference.Order, String> key = Reference.Order::category;
        for (GroupPercentiles row : rows) {
            List<Long> amounts = REF.amounts(key, row.key());
            assertThat(row.orders()).isEqualTo(amounts.size());
            assertThat(row.p50()).isCloseTo(Reference.quantileCont(amounts, 0.5), within(1e-6));
            assertThat(row.p90()).isCloseTo(Reference.quantileCont(amounts, 0.9), within(1e-6));
            assertThat(row.p99()).isCloseTo(Reference.quantileCont(amounts, 0.99), within(1e-6));
        }
    }

    @ParameterizedTest
    @EnumSource(Source.class)
    void shouldPivotRevenueByCountryAndCategory(Source source) {
        PivotTable table = queries.pivotRevenue(source, Dimension.COUNTRY, Dimension.CATEGORY);

        assertThat(table.columns()).containsExactly("books", "games", "music", "tools");
        assertThat(table.rows()).extracting(AnalyticsQueryService.PivotRow::key)
                .containsExactly("BR", "DE", "IN", "JP", "US");
        Map<String, Long> cells = REF.revenueBy(o -> o.country() + "|" + o.category());
        table.rows().forEach(row -> row.values().forEach((category, value) ->
                assertThat(value).isEqualTo(cells.getOrDefault(row.key() + "|" + category, 0L))));
    }

    @Test
    void shouldRejectPivotOfADimensionAgainstItself() {
        assertThatThrownBy(() -> queries.pivotRevenue(Source.PARQUET, Dimension.COUNTRY, Dimension.COUNTRY))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void shouldRejectOutOfRangeLimits() {
        assertThatThrownBy(() -> queries.revenueBy(Source.PARQUET, Dimension.COUNTRY, SortField.KEY, "ASC", 0))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> queries.topOrdersPerGroup(Source.PARQUET, Dimension.COUNTRY, 1001))
                .isInstanceOf(InvalidRequestException.class);
    }
}
