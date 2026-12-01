package com.anupam.pg17.info;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@link PgInfoRepository} backed by {@link JdbcClient}. Statements match {@code sql/40-uuid-functions.sql}
 * and {@code sql/50-monitoring-views.sql}.
 *
 * @author Anupam
 */
@Repository
public class JdbcPgInfoRepository implements PgInfoRepository {

    private static final RowMapper<WaitEvent> WAIT_EVENT = (rs, i) -> new WaitEvent(
            rs.getString("type"), rs.getString("name"), rs.getString("description"));

    private final JdbcClient jdbc;

    /**
     * Creates the repository.
     *
     * @param jdbc JDBC client
     */
    public JdbcPgInfoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UuidInfo inspectUuid(String uuid) {
        return jdbc.sql("SELECT uuid_extract_version(CAST(:u AS uuid)) AS version, "
                        + "uuid_extract_timestamp(CAST(:u AS uuid)) AS ts")
                .param("u", uuid)
                .query((rs, i) -> {
                    OffsetDateTime ts = rs.getObject("ts", OffsetDateTime.class);
                    return new UuidInfo(uuid, rs.getObject("version", Integer.class),
                            ts == null ? null : ts.toInstant());
                })
                .single();
    }

    @Override
    public CheckpointerStats checkpointer() {
        return jdbc.sql("SELECT num_timed, num_requested, buffers_written, write_time, sync_time "
                        + "FROM pg_stat_checkpointer")
                .query((rs, i) -> new CheckpointerStats(
                        rs.getLong("num_timed"),
                        rs.getLong("num_requested"),
                        rs.getLong("buffers_written"),
                        rs.getDouble("write_time"),
                        rs.getDouble("sync_time")))
                .single();
    }

    @Override
    public List<WaitEvent> waitEvents(String name) {
        if (name == null || name.isBlank()) {
            return jdbc.sql("SELECT type, name, description FROM pg_wait_events ORDER BY type, name LIMIT 50")
                    .query(WAIT_EVENT)
                    .list();
        }
        return jdbc.sql("SELECT type, name, description FROM pg_wait_events WHERE name = :name "
                        + "ORDER BY type, name")
                .param("name", name)
                .query(WAIT_EVENT)
                .list();
    }
}
