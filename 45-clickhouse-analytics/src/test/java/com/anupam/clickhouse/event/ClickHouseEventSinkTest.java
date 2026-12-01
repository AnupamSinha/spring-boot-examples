package com.anupam.clickhouse.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;

/** Verifies how events are bound to the INSERT statement, using a recording JdbcTemplate. */
class ClickHouseEventSinkTest {

    /** JdbcTemplate that records batch calls instead of touching a database. */
    private static final class RecordingJdbcTemplate extends JdbcTemplate {
        String sql;
        BatchPreparedStatementSetter setter;

        @Override
        public int[] batchUpdate(String sql, BatchPreparedStatementSetter pss) {
            this.sql = sql;
            this.setter = pss;
            return new int[pss.getBatchSize()];
        }
    }

    @Test
    void bindsEveryColumnOfEveryEventInOneBatch() throws Exception {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        ClickHouseEventSink sink = new ClickHouseEventSink(jdbc);
        UUID id = UUID.randomUUID();
        List<Event> batch = new ArrayList<>();
        batch.add(new Event(id, "purchase", 42L, "sess", "DE", "ios", new BigDecimal("12.50"), 250,
                Instant.parse("2024-05-08T10:15:30Z")));
        batch.add(new Event(UUID.randomUUID(), "view", 7L, "", "US", "web", BigDecimal.ZERO, 0,
                Instant.parse("2024-05-08T10:15:31Z")));

        sink.writeBatch(batch);

        assertThat(jdbc.sql).contains("INSERT INTO events").contains("VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)");
        assertThat(jdbc.setter.getBatchSize()).isEqualTo(2);

        PreparedStatement ps = mock(PreparedStatement.class);
        jdbc.setter.setValues(ps, 0);
        verify(ps).setString(1, id.toString());
        verify(ps).setString(2, "purchase");
        verify(ps).setLong(3, 42L);
        verify(ps).setString(4, "sess");
        verify(ps).setString(5, "DE");
        verify(ps).setString(6, "ios");
        verify(ps).setBigDecimal(7, new BigDecimal("12.50"));
        verify(ps).setInt(8, 250);
        verify(ps).setObject(9, LocalDateTime.of(2024, 5, 8, 10, 15, 30));
    }
}
