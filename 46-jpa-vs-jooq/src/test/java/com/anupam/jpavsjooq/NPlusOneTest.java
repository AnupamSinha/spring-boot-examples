package com.anupam.jpavsjooq;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.jpavsjooq.domain.OrderService;
import com.anupam.jpavsjooq.domain.PendingOrder;
import com.anupam.jpavsjooq.jpa.JpaOrderRepository;
import com.anupam.jpavsjooq.jpa.JpaPendingOrders;
import com.anupam.jpavsjooq.jpa.OrderSummaryProjection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Counts the SQL statements Hibernate prepares for the "pending orders" use case. The naive
 * version issues 1 + (distinct customers) + (orders) statements; the fixes issue a small constant.
 * The assertions are on statement counts from {@link Statistics#getPrepareStatementCount()},
 * never on time.
 */
class NPlusOneTest extends AbstractIntegrationTest {

    @Autowired
    JpaPendingOrders pendingOrders;

    @Autowired
    JpaOrderRepository orderRepository;

    private List<PendingOrder> expected() {
        return service("jooq").pendingOrders();
    }

    private int pendingCount() {
        return expected().size();
    }

    private int distinctCustomers() {
        Set<String> emails = expected().stream().map(PendingOrder::customerEmail).collect(Collectors.toSet());
        return emails.size();
    }

    @Test
    void datasetIsLargeEnoughForTheCountsToMeanSomething() {
        assertThat(pendingCount()).isGreaterThanOrEqualTo(10);
        assertThat(distinctCustomers()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void naiveVersionIssuesOnePlusCustomersPlusOrdersStatements() {
        Statistics stats = freshStatistics();

        List<PendingOrder> result = pendingOrders.naive();

        // 1 for the orders, 1 per distinct customer (the session reuses a loaded customer),
        // 1 per order for its items.
        assertThat(stats.getPrepareStatementCount()).isEqualTo(1 + distinctCustomers() + pendingCount());
        assertThat(result).isEqualTo(expected());
    }

    @Test
    void entityGraphRemovesTheCustomerQueriesButNotTheItemQueries() {
        Statistics stats = freshStatistics();

        List<PendingOrder> result = pendingOrders.entityGraphOnly();

        assertThat(stats.getPrepareStatementCount()).isEqualTo(1 + pendingCount());
        assertThat(result).isEqualTo(expected());
    }

    @Test
    void joinFetchLoadsEverythingInOneStatement() {
        Statistics stats = freshStatistics();

        List<PendingOrder> result = pendingOrders.joinFetch();

        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
        assertThat(result).isEqualTo(expected());
    }

    @Test
    void batchFetchingTurnsNQueriesIntoNOverBatchSize() {
        Statistics stats = freshStatistics();

        List<PendingOrder> result = pendingOrders.batchFetch();

        // 1 for the orders + ceil(customers / 50) + ceil(orders / 50) = 3 for this dataset
        assertThat(stats.getPrepareStatementCount()).isEqualTo(3);
        assertThat(result).isEqualTo(expected());
    }

    @Test
    void dtoProjectionIsOneStatement() {
        Statistics stats = freshStatistics();

        List<PendingOrder> result = pendingOrders.projection();

        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
        assertThat(result).isEqualTo(expected());
    }

    @Test
    void interfaceProjectionIsOneStatement() {
        Statistics stats = freshStatistics();

        List<OrderSummaryProjection> rows = orderRepository.findAllProjectedBy();

        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
        assertThat(rows).hasSize(60);
        assertThat(rows.getFirst().getStatus()).isNotNull();
    }

    @Test
    void theServiceMethodForPendingOrdersUsesTheProjection() {
        Statistics stats = freshStatistics();

        List<PendingOrder> result = service("jpa").pendingOrders();

        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
        assertThat(result).isEqualTo(expected());
    }

    @Test
    void findByIdWithDetailsIsOneStatementThroughTheEntityGraph() {
        Statistics stats = freshStatistics();

        OrderService jpa = service("jpa");
        assertThat(jpa.findById(1)).isPresent();

        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
    }
}
