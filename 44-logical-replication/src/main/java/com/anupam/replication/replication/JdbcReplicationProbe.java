package com.anupam.replication.replication;

import com.anupam.replication.routing.Database;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link ReplicationProbe} that queries pg_replication_slots and pg_stat_replication on the publisher.
 */
public class JdbcReplicationProbe implements ReplicationProbe {

    private static final String SAMPLE_SQL = """
            SELECT s.slot_name,
                   s.active,
                   s.wal_status,
                   pg_current_wal_lsn()::text   AS current_lsn,
                   s.restart_lsn::text          AS restart_lsn,
                   s.confirmed_flush_lsn::text  AS confirmed_flush_lsn,
                   (SELECT extract(epoch FROM r.replay_lag)::float8
                      FROM pg_stat_replication r
                     WHERE r.pid = s.active_pid) AS replay_lag_seconds
              FROM pg_replication_slots s
             WHERE s.slot_name = ? AND s.slot_type = 'logical'
            """;

    private final Map<Database, JdbcClient> clients;

    /**
     * Creates the probe.
     *
     * @param clients one JdbcClient per database, each bound directly to that database (not the routing one)
     */
    public JdbcReplicationProbe(Map<Database, JdbcClient> clients) {
        this.clients = Map.copyOf(clients);
    }

    @Override
    public Lsn currentLsn(Database publisher) {
        String text = clients.get(publisher).sql("SELECT pg_current_wal_lsn()::text").query(String.class).single();
        return Lsn.parse(text);
    }

    @Override
    public Optional<LagSample> sample(Database publisher, String slotName) {
        return clients.get(publisher).sql(SAMPLE_SQL).param(slotName).query((rs, rowNum) -> {
            String restart = rs.getString("restart_lsn");
            String confirmed = rs.getString("confirmed_flush_lsn");
            double lag = rs.getDouble("replay_lag_seconds");
            Double lagSeconds = rs.wasNull() ? null : lag;
            return new LagSample(
                    rs.getString("slot_name"),
                    rs.getBoolean("active"),
                    rs.getString("wal_status"),
                    Lsn.parse(rs.getString("current_lsn")),
                    restart == null ? null : Lsn.parse(restart),
                    confirmed == null ? null : Lsn.parse(confirmed),
                    lagSeconds);
        }).optional();
    }
}
