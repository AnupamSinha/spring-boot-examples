package com.anupam.clickhouse.event;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Writes batches into the {@code events} table with one JDBC batch ({@code addBatch} /
 * {@code executeBatch}), which the ClickHouse driver sends as a single insert.
 *
 * <p>{@code event_time} is a {@code DateTime('UTC')} column, so the instant is passed as a
 * {@link LocalDateTime} in UTC.
 */
public class ClickHouseEventSink implements EventSink {

    static final String INSERT_SQL = """
            INSERT INTO events
            (event_id, event_type, user_id, session_id, country, device, amount, duration_ms, event_time)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbc;

    /** Creates a sink on the given template. */
    public ClickHouseEventSink(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void writeBatch(List<Event> batch) {
        jdbc.batchUpdate(INSERT_SQL, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                Event e = batch.get(i);
                ps.setString(1, e.eventId().toString());
                ps.setString(2, e.eventType());
                ps.setLong(3, e.userId());
                ps.setString(4, e.sessionId());
                ps.setString(5, e.country());
                ps.setString(6, e.device());
                ps.setBigDecimal(7, e.amount());
                ps.setInt(8, e.durationMs());
                ps.setObject(9, LocalDateTime.ofInstant(e.eventTime(), ZoneOffset.UTC));
            }

            @Override
            public int getBatchSize() {
                return batch.size();
            }
        });
    }
}
