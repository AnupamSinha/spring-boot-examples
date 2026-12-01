package com.anupam.jpavsjooq;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.jpavsjooq.domain.CustomerSpend;
import com.anupam.jpavsjooq.domain.MonthlyRevenue;
import com.anupam.jpavsjooq.domain.NewOrder;
import com.anupam.jpavsjooq.domain.OrderFilter;
import com.anupam.jpavsjooq.domain.OrderRow;
import com.anupam.jpavsjooq.domain.OrderService;
import com.anupam.jpavsjooq.domain.OrderView;
import com.anupam.jpavsjooq.seed.SampleDataLoader;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * All four implementations must return identical results on the same data. The JPA result is
 * the baseline; each query is also checked against an oracle computed in plain Java, so four
 * implementations that are wrong in the same way would still fail.
 */
class EquivalenceTest extends AbstractIntegrationTest {

    private static final OffsetDateTime FEB_1 = OffsetDateTime.of(2025, 2, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime JAN_1 = OffsetDateTime.of(2025, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime JUL_1 = OffsetDateTime.of(2025, 7, 1, 0, 0, 0, 0, ZoneOffset.UTC);

    @Test
    void fourImplementationsAreRegistered() {
        assertThat(services).extracting(OrderService::implementationName)
                .containsExactlyInAnyOrder("jpa", "jooq", "jdbc-client", "spring-data-jdbc");
    }

    @Test
    void findByIdReturnsTheSameOrderWithItems() {
        OrderView expected = service("jpa").findById(1).orElseThrow();

        // Independent expectation derived from the dataset rules, not from any implementation.
        assertThat(expected.customerEmail()).isEqualTo("customer08@example.com");
        assertThat(expected.status()).isEqualTo("PAID");
        assertThat(expected.version()).isZero();
        assertThat(expected.items()).hasSize(2);
        assertThat(expected.totalCents()).isEqualTo(4875);
        assertThat(expected.items().stream().mapToLong(i -> i.quantity() * i.unitPriceCents()).sum())
                .isEqualTo(expected.totalCents());

        for (OrderService s : services) {
            for (long id = 1; id <= SampleDataLoader.ORDERS; id++) {
                assertThat(s.findById(id)).as("%s findById(%d)", s.implementationName(), id)
                        .isEqualTo(service("jpa").findById(id));
            }
            assertThat(s.findById(9999)).as(s.implementationName()).isEmpty();
        }
    }

    @Test
    void topCustomersMatchesAnOracle() {
        List<CustomerSpend> oracle = topCustomersOracle(FEB_1, 5);
        assertThat(oracle).hasSize(5);

        for (OrderService s : services) {
            assertThat(s.topCustomers(FEB_1, 5)).as(s.implementationName()).isEqualTo(oracle);
            assertThat(s.topCustomers(JAN_1, 100)).as(s.implementationName() + " all")
                    .isEqualTo(topCustomersOracle(JAN_1, 100));
        }
    }

    @Test
    void monthlyRevenueWithWindowFunctionMatchesAnOracle() {
        List<MonthlyRevenue> oracle = monthlyRevenueOracle(JAN_1, JUL_1);
        assertThat(oracle).hasSizeGreaterThanOrEqualTo(4);
        assertThat(oracle.getFirst().previousMonthRevenueCents()).isNull();
        assertThat(oracle.get(1).previousMonthRevenueCents()).isEqualTo(oracle.getFirst().revenueCents());

        for (OrderService s : services) {
            assertThat(s.monthlyRevenue(JAN_1, JUL_1)).as(s.implementationName()).isEqualTo(oracle);
        }
    }

    @Test
    void monthlyRevenueRangeIsHalfOpen() {
        OffsetDateTime febStart = OffsetDateTime.of(2025, 2, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        for (OrderService s : services) {
            List<MonthlyRevenue> rows = s.monthlyRevenue(JAN_1, febStart);
            assertThat(rows).as(s.implementationName()).hasSize(1);
            assertThat(rows.getFirst().month()).isEqualTo(JAN_1);
        }
    }

    @Test
    void dynamicFilteringReturnsTheSameRows() {
        List<OrderFilter> filters = List.of(
                OrderFilter.none(),
                new OrderFilter("PAID", null, null),
                new OrderFilter(null, 8L, null),
                new OrderFilter(null, null, FEB_1),
                new OrderFilter("SHIPPED", 3L, JAN_1),
                new OrderFilter("NO_SUCH_STATUS", null, null));

        for (OrderFilter filter : filters) {
            List<OrderRow> oracle = allRows().stream()
                    .filter(r -> filter.status() == null || r.status().equals(filter.status()))
                    .filter(r -> filter.customerId() == null || r.customerId() == filter.customerId())
                    .filter(r -> filter.createdFrom() == null || !r.createdAt().isBefore(filter.createdFrom()))
                    .limit(25)
                    .toList();
            for (OrderService s : services) {
                assertThat(s.search(filter, 25)).as("%s %s", s.implementationName(), filter).isEqualTo(oracle);
            }
        }
        assertThat(service("jpa").search(new OrderFilter("PAID", null, null), 25)).isNotEmpty();
    }

    @Test
    void batchInsertWritesTheSameRows() {
        List<NewOrder> toInsert = IntStream.rangeClosed(1, 10)
                .mapToObj(i -> new NewOrder(i % 3 + 1, "IMPORTED", 1000L * i,
                        OffsetDateTime.of(2025, 6, 1, 8, 0, 0, 0, ZoneOffset.UTC).plusMinutes(i)))
                .toList();

        List<List<OrderRow>> results = new ArrayList<>();
        for (OrderService s : services) {
            sampleData.reload();
            assertThat(s.insertOrders(toInsert)).as(s.implementationName()).isEqualTo(10);
            results.add(s.search(new OrderFilter("IMPORTED", null, null), 100));
        }

        assertThat(results.getFirst()).hasSize(10);
        assertThat(results).allSatisfy(rows -> assertThat(rows).isEqualTo(results.getFirst()));
        assertThat(results.getFirst().getFirst().id()).isEqualTo(SampleDataLoader.ORDERS + 10L);
    }

    @Test
    void pendingOrdersAreTheSame() {
        List<?> expected = service("jpa").pendingOrders();
        assertThat(expected).hasSize((int) IntStream.rangeClosed(1, SampleDataLoader.ORDERS)
                .filter(i -> SampleDataLoader.statusOf(i).equals("PENDING")).count());
        for (OrderService s : services) {
            assertThat(s.pendingOrders()).as(s.implementationName()).isEqualTo(expected);
        }
    }

    @Test
    void updateStatusReturnsTheSameOrder() {
        List<OrderView> results = new ArrayList<>();
        for (OrderService s : services) {
            sampleData.reload();
            results.add(s.updateStatus(5, "SHIPPED", 0));
        }
        assertThat(results.getFirst().status()).isEqualTo("SHIPPED");
        assertThat(results.getFirst().version()).isEqualTo(1);
        assertThat(results).allSatisfy(v -> assertThat(v).isEqualTo(results.getFirst()));
    }

    // ----- oracles: plain Java over the rows, no persistence tool involved -----

    private List<OrderRow> allRows() {
        // newest first, id as tiebreaker; built from findById so it does not use the search path
        return IntStream.rangeClosed(1, SampleDataLoader.ORDERS)
                .mapToObj(id -> service("jooq").findById(id).orElseThrow())
                .map(v -> new OrderRow(v.id(), v.customerId(), v.customerEmail(), v.status(), v.totalCents(), v.createdAt()))
                .sorted(Comparator.comparing(OrderRow::createdAt).thenComparing(OrderRow::id).reversed())
                .toList();
    }

    private List<CustomerSpend> topCustomersOracle(OffsetDateTime since, int limit) {
        Map<Long, List<OrderRow>> byCustomer = allRows().stream()
                .filter(r -> !r.status().equals(OrderService.CANCELLED))
                .filter(r -> !r.createdAt().isBefore(since))
                .collect(Collectors.groupingBy(OrderRow::customerId));
        return byCustomer.entrySet().stream()
                .map(e -> new CustomerSpend(e.getKey(), e.getValue().getFirst().customerEmail(),
                        e.getValue().stream().mapToLong(OrderRow::totalCents).sum(), e.getValue().size()))
                .sorted(Comparator.comparingLong(CustomerSpend::totalSpentCents).reversed()
                        .thenComparingLong(CustomerSpend::customerId))
                .limit(limit)
                .toList();
    }

    private List<MonthlyRevenue> monthlyRevenueOracle(OffsetDateTime from, OffsetDateTime to) {
        TreeMap<YearMonth, List<OrderRow>> byMonth = allRows().stream()
                .filter(r -> !r.status().equals(OrderService.CANCELLED))
                .filter(r -> !r.createdAt().isBefore(from) && r.createdAt().isBefore(to))
                .collect(Collectors.groupingBy(r -> YearMonth.from(r.createdAt()), TreeMap::new, Collectors.toList()));
        List<MonthlyRevenue> result = new ArrayList<>();
        Long previous = null;
        for (Map.Entry<YearMonth, List<OrderRow>> e : byMonth.entrySet()) {
            long revenue = e.getValue().stream().mapToLong(OrderRow::totalCents).sum();
            result.add(new MonthlyRevenue(e.getKey().atDay(1).atStartOfDay().atOffset(ZoneOffset.UTC),
                    revenue, previous, e.getValue().size()));
            previous = revenue;
        }
        return result;
    }
}
