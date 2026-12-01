package com.anupam.duckdb;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.anupam.duckdb.cache.AnalyticsCacheService;
import com.anupam.duckdb.cache.OltpOrderRepository;
import com.anupam.duckdb.cache.OltpOrderRepository.CountryRevenue;
import com.anupam.duckdb.cache.OltpOrderRepository.NewOrder;
import com.anupam.duckdb.cache.OltpSeeder;
import com.anupam.duckdb.query.OrderStreamService;
import com.anupam.duckdb.query.OrderStreamService.OrderRow;
import com.anupam.duckdb.query.Source;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/** The H2 to DuckDB analytics cache and the result-streaming example. */
class CacheAndStreamTest extends AbstractDuckDbTest {

    @Autowired
    private AnalyticsCacheService cache;
    @Autowired
    private OltpOrderRepository oltp;
    @Autowired
    private OrderStreamService streams;

    @Test
    void shouldLoadTheSeededOltpOrdersIntoDuckDb() {
        // Other tests in this class add orders, so compare with the OLTP state after a refresh.
        cache.refresh();
        assertThat(cache.status().rows()).isGreaterThanOrEqualTo(OltpSeeder.ORDERS).isEqualTo(oltp.count());
        assertThat(cache.revenueByCountry()).isEqualTo(oltp.revenueByCountry());
    }

    @Test
    void shouldServeStaleDataUntilTheNextRefresh() {
        List<CountryRevenue> before = cache.revenueByCountry();
        long usBefore = before.stream().filter(c -> c.country().equals("US")).findFirst().orElseThrow().revenueCents();

        oltp.insert(new NewOrder(1, "US", "books", 12_345, LocalDateTime.of(2024, 5, 1, 0, 0)));

        long oltpUs = oltp.revenueByCountry().stream().filter(c -> c.country().equals("US")).findFirst().orElseThrow()
                .revenueCents();
        long cachedUs = cache.revenueByCountry().stream().filter(c -> c.country().equals("US")).findFirst()
                .orElseThrow().revenueCents();
        assertThat(oltpUs).isEqualTo(usBefore + 12_345);
        assertThat(cachedUs).isEqualTo(usBefore);

        cache.refresh();

        long refreshedUs = cache.revenueByCountry().stream().filter(c -> c.country().equals("US")).findFirst()
                .orElseThrow().revenueCents();
        assertThat(refreshedUs).isEqualTo(oltpUs);
        assertThat(cache.status().rows()).isEqualTo(oltp.count());
    }

    @Test
    void shouldStreamEveryRowInOrderIdOrder() {
        List<OrderRow> rows = new ArrayList<>();
        long delivered = streams.stream(Source.PARQUET, null, 0, rows::add);

        assertThat(delivered).isEqualTo(ROWS);
        assertThat(rows).hasSize(ROWS);
        assertThat(rows.get(0).orderId()).isEqualTo(1);
        assertThat(rows.get(ROWS - 1).orderId()).isEqualTo(ROWS);
        assertThat(rows.stream().mapToLong(OrderRow::amountCents).sum()).isEqualTo(REF.totalRevenue());
        assertThat(rows).extracting(OrderRow::orderId).isSorted();
    }

    @Test
    void shouldStreamFilteredAndLimitedRowsFromCsv() {
        List<OrderRow> rows = new ArrayList<>();
        long delivered = streams.stream(Source.CSV, "de", 100, rows::add);

        assertThat(delivered).isEqualTo(100);
        assertThat(rows).allMatch(r -> r.country().equals("DE"));
        List<Reference.Order> expected = REF.orders().stream().filter(o -> o.country().equals("DE")).limit(100).toList();
        assertThat(rows).extracting(OrderRow::orderId)
                .containsExactlyElementsOf(expected.stream().map(Reference.Order::id).toList());
    }

    @Test
    void shouldReleaseTheConnectionWhenTheConsumerAborts() {
        try {
            streams.stream(Source.PARQUET, null, 0, row -> {
                throw new IllegalStateException("client went away");
            });
        } catch (IllegalStateException expected) {
            assertThat(expected).hasMessage("client went away");
        }
        // The engine is still usable afterwards.
        assertThat(streams.stream(Source.PARQUET, null, 5, r -> { })).isEqualTo(5);
    }
}
