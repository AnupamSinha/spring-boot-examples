package com.anupam.replication.orders;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@link OrderStore} on the lab schema, using the routing DataSource through a {@link JdbcClient}. */
@Repository
public class JdbcOrderStore implements OrderStore {

    private final JdbcClient jdbc;

    /**
     * Creates the store.
     *
     * @param jdbc client on the primary (routing) DataSource
     */
    public JdbcOrderStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long insert(long userId, long totalCents) {
        return jdbc.sql("INSERT INTO orders (user_id, total_cents) VALUES (?, ?) RETURNING id")
                .param(userId).param(totalCents).query(Long.class).single();
    }

    @Override
    public Optional<Order> find(long id) {
        return jdbc.sql("SELECT id, user_id, status, total_cents, created_at FROM orders WHERE id = ?")
                .param(id)
                .query((rs, n) -> new Order(rs.getLong("id"), rs.getLong("user_id"), rs.getString("status"),
                        rs.getLong("total_cents"), rs.getObject("created_at", java.time.OffsetDateTime.class).toInstant()))
                .optional();
    }

    @Override
    public long count() {
        return jdbc.sql("SELECT count(*) FROM orders").query(Long.class).single();
    }
}
