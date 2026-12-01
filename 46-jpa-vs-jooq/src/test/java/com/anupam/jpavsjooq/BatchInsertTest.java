package com.anupam.jpavsjooq;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.jpavsjooq.domain.NewOrder;
import com.anupam.jpavsjooq.jpa.JpaBatchWriter;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Batch insert behaviour of Hibernate with the same settings ({@code hibernate.jdbc.batch_size=50})
 * and two id strategies. The assertions are on the number of JDBC statements Hibernate prepares,
 * not on time. Inserting 120 rows with {@code IDENTITY} prepares one statement per row; with a
 * {@code SEQUENCE} (allocation size 50) the inserts are queued and sent in batches.
 */
class BatchInsertTest extends AbstractIntegrationTest {

    private static final int ROWS = 120;
    private static final int BATCH_SIZE = 50;

    @Autowired
    JpaBatchWriter writer;

    @Autowired
    JdbcTemplate jdbc;

    private static List<NewOrder> rows() {
        return IntStream.rangeClosed(1, ROWS)
                .mapToObj(i -> new NewOrder(i % 12 + 1, "IMPORTED", 100L * i,
                        OffsetDateTime.of(2025, 6, 1, 0, 0, 0, 0, ZoneOffset.UTC).plusMinutes(i)))
                .toList();
    }

    @Test
    void identityPreparesOneInsertPerRow() {
        Statistics stats = freshStatistics();

        int inserted = writer.insertWithIdentity(rows());

        assertThat(inserted).isEqualTo(ROWS);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE status = 'IMPORTED'", Long.class))
                .isEqualTo(ROWS);
        assertThat(stats.getPrepareStatementCount()).isEqualTo(ROWS);
    }

    @Test
    void sequenceSendsTheInsertsInBatches() {
        Statistics stats = freshStatistics();

        int inserted = writer.insertWithSequence(rows());

        assertThat(inserted).isEqualTo(ROWS);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM orders_batched WHERE status = 'IMPORTED'", Long.class))
                .isEqualTo(ROWS);

        long expectedInsertBatches = (ROWS + BATCH_SIZE - 1) / BATCH_SIZE;
        // Sequence round trips: one per allocationSize ids, plus the first call that initialises the optimizer.
        long expectedSequenceCalls = (ROWS + BATCH_SIZE - 1) / BATCH_SIZE + 1;
        assertThat(stats.getPrepareStatementCount()).isEqualTo(expectedInsertBatches + expectedSequenceCalls);
    }

    @Test
    void sequenceNeedsFarFewerStatementsThanIdentityForTheSameRows() {
        Statistics identityStats = freshStatistics();
        writer.insertWithIdentity(rows());
        long identityStatements = identityStats.getPrepareStatementCount();

        Statistics sequenceStats = freshStatistics();
        writer.insertWithSequence(rows());
        long sequenceStatements = sequenceStats.getPrepareStatementCount();

        assertThat(sequenceStatements).isLessThan(identityStatements / 10);
    }

    @Test
    void identityKeepsCountingOneStatementPerRowEvenWithBatchingEnabled() {
        Statistics stats = freshStatistics();

        writer.insertWithIdentity(rows().subList(0, 60));

        // 60 rows exceed batch_size=50, yet nothing was batched
        assertThat(stats.getPrepareStatementCount()).isEqualTo(60);
    }
}
