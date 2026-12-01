package com.anupam.jpavsjooq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.jpavsjooq.domain.OrderNotFoundException;
import com.anupam.jpavsjooq.domain.OrderService;
import com.anupam.jpavsjooq.domain.OrderView;
import com.anupam.jpavsjooq.jpa.JpaOrderRepository;
import com.anupam.jpavsjooq.jpa.OrderEntity;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lost updates are rejected by all four implementations: Hibernate and Spring Data JDBC through
 * {@code @Version}, jOOQ and JdbcClient through a hand-written {@code WHERE version = ?}.
 */
class OptimisticLockTest extends AbstractIntegrationTest {

    @Autowired
    JpaOrderRepository orderRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void aStaleVersionIsRejectedAndTheFirstWriteSurvives() {
        for (OrderService s : services) {
            sampleData.reload();

            OrderView updated = s.updateStatus(1, "SHIPPED", 0);
            assertThat(updated.version()).as(s.implementationName()).isEqualTo(1);
            assertThat(updated.status()).isEqualTo("SHIPPED");

            assertThatThrownBy(() -> s.updateStatus(1, "CANCELLED", 0))
                    .as(s.implementationName())
                    .isInstanceOf(OptimisticLockingFailureException.class);

            OrderView stored = s.findById(1).orElseThrow();
            assertThat(stored.status()).as(s.implementationName()).isEqualTo("SHIPPED");
            assertThat(stored.version()).isEqualTo(1);
        }
    }

    @Test
    void theCurrentVersionSucceedsRepeatedly() {
        for (OrderService s : services) {
            sampleData.reload();
            s.updateStatus(2, "PAID", 0);
            s.updateStatus(2, "SHIPPED", 1);
            assertThat(s.findById(2).orElseThrow().version()).as(s.implementationName()).isEqualTo(2);
        }
    }

    @Test
    void updatingAMissingOrderIsNotReportedAsALockConflict() {
        for (OrderService s : services) {
            assertThatThrownBy(() -> s.updateStatus(9999, "PAID", 0))
                    .as(s.implementationName())
                    .isInstanceOf(OrderNotFoundException.class);
        }
    }

    @Test
    void hibernateDetectsAConflictOnItsOwnAtFlushTime() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            OrderEntity order = orderRepository.findById(1L).orElseThrow();   // version 0 is now in memory
            jdbc.update("UPDATE orders SET version = version + 1 WHERE id = 1"); // someone else commits first
            order.setStatus("CANCELLED");
            orderRepository.flush();                                           // UPDATE ... WHERE version = 0
        })).isInstanceOf(OptimisticLockingFailureException.class);

        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE id = 1", String.class)).isEqualTo("PAID");
    }

    @Test
    void ofTwoConcurrentWritersWithTheSameVersionExactlyOneWins() throws Exception {
        for (OrderService s : services) {
            sampleData.reload();
            ExecutorService executor = Executors.newFixedThreadPool(2);
            try {
                CountDownLatch start = new CountDownLatch(1);
                Callable<Boolean> writerA = writer(s, "SHIPPED", start);
                Callable<Boolean> writerB = writer(s, "CANCELLED", start);
                Future<Boolean> a = executor.submit(writerA);
                Future<Boolean> b = executor.submit(writerB);
                start.countDown();

                boolean aWon = a.get(30, TimeUnit.SECONDS);
                boolean bWon = b.get(30, TimeUnit.SECONDS);

                assertThat(aWon ^ bWon).as("%s: exactly one writer wins", s.implementationName()).isTrue();
                assertThat(s.findById(1).orElseThrow().version()).isEqualTo(1);
            } finally {
                executor.shutdownNow();
            }
        }
    }

    private static Callable<Boolean> writer(OrderService service, String status, CountDownLatch start) {
        return () -> {
            start.await();
            try {
                service.updateStatus(1, status, 0);
                return true;
            } catch (OptimisticLockingFailureException e) {
                return false;
            }
        };
    }
}
