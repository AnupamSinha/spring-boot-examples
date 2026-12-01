package com.anupam.jpavsjooq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.jpavsjooq.mixed.CustomerOrderSummary;
import com.anupam.jpavsjooq.mixed.MixedOrderService;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * JPA for writes and jOOQ for reads share one DataSource and one transaction. Because H2 runs
 * at READ COMMITTED, another connection cannot see uncommitted rows, so a jOOQ query that does
 * see a JPA write proves both ran on the same connection.
 */
class TransactionSharingTest extends AbstractIntegrationTest {

    private static final OffsetDateTime WHEN = OffsetDateTime.of(2025, 5, 1, 12, 0, 0, 0, ZoneOffset.UTC);

    @Autowired
    MixedOrderService mixed;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    private long ordersOfCustomer(long customerId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE customer_id = ?", Long.class, customerId);
    }

    @Test
    void theTransactionManagerIsTheJpaOne() {
        assertThat(transactionManager).isInstanceOf(JpaTransactionManager.class);
    }

    @Test
    void jooqSeesAJpaWriteInTheSameTransaction() {
        long before = ordersOfCustomer(8);
        long totalBefore = jdbc.queryForObject("SELECT SUM(total_cents) FROM orders WHERE customer_id = 8", Long.class);

        CustomerOrderSummary summary = mixed.placeOrderAndSummarize(8, 7777, WHEN);

        assertThat(summary.orderCount()).isEqualTo(before + 1);
        assertThat(summary.totalCents()).isEqualTo(totalBefore + 7777);
        assertThat(ordersOfCustomer(8)).isEqualTo(before + 1);   // and it committed
    }

    @Test
    void anotherConnectionDoesNotSeeTheUncommittedWrite() {
        long before = ordersOfCustomer(8);
        TransactionTemplate outer = new TransactionTemplate(transactionManager);
        TransactionTemplate separate = new TransactionTemplate(transactionManager);
        separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        long[] seen = outer.execute(status -> {
            CustomerOrderSummary inside = mixed.placeOrderAndSummarize(8, 100, WHEN);   // joins the outer transaction
            Long fromOtherConnection = separate.execute(s -> ordersOfCustomer(8));      // new transaction, new connection
            status.setRollbackOnly();
            return new long[]{inside.orderCount(), fromOtherConnection};
        });

        assertThat(seen[0]).as("same transaction sees the row").isEqualTo(before + 1);
        assertThat(seen[1]).as("a different connection does not").isEqualTo(before);
        assertThat(ordersOfCustomer(8)).as("rolled back").isEqualTo(before);
    }

    @Test
    void aRollbackUndoesBothTools() {
        long before = ordersOfCustomer(8);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            mixed.placeOrderAndSummarize(8, 100, WHEN);
            throw new IllegalStateException("fail after the write");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(ordersOfCustomer(8)).isEqualTo(before);
    }

    @Test
    void jooqMissesAnUnflushedJpaUpdate() {
        long cancelled = jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE status = 'CANCELLED'", Long.class);

        assertThat(mixed.cancelAndCount(1, false)).as("no flush: jOOQ reads the old row").isEqualTo(cancelled);
        // the change is flushed at commit, so it is in the database afterwards
        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE id = 1", String.class)).isEqualTo("CANCELLED");
    }

    @Test
    void jooqSeesTheJpaUpdateAfterAnExplicitFlush() {
        long cancelled = jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE status = 'CANCELLED'", Long.class);

        assertThat(mixed.cancelAndCount(1, true)).isEqualTo(cancelled + 1);
    }

    @Test
    void aManagedEntityIsStaleAfterAJooqUpdateUnlessRefreshed() {
        assertThat(mixed.statusSeenByJpaAfterJooqUpdate(1, "SHIPPED", false)).isEqualTo("PAID");
        assertThat(mixed.statusSeenByJpaAfterJooqUpdate(2, "CANCELLED", true)).isEqualTo("CANCELLED");
    }
}
