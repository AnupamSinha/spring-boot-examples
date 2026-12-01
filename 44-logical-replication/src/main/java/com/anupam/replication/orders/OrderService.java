package com.anupam.replication.orders;

import com.anupam.replication.cutover.WriteExecutor;
import com.anupam.replication.routing.Database;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Order use cases. Every write goes through the {@link WriteExecutor}, so it is held while a switch is in
 * progress and always runs against the database the gate permitted.
 */
@Service
public class OrderService {

    private final OrderStore store;
    private final WriteExecutor writes;

    /**
     * Creates the service.
     *
     * @param store  order persistence
     * @param writes runs writes inside the write gate
     */
    public OrderService(OrderStore store, WriteExecutor writes) {
        this.store = store;
        this.writes = writes;
    }

    /**
     * Creates an order.
     *
     * @param userId     the ordering user, positive
     * @param totalCents the total in cents, not negative
     * @return the new id and the database that took the write
     * @throws IllegalArgumentException            if an argument is out of range
     * @throws com.anupam.replication.cutover.WritePausedException if a switch kept the gate closed too long
     */
    public CreatedOrder create(long userId, long totalCents) {
        if (userId <= 0) {
            throw new IllegalArgumentException("userId must be positive");
        }
        if (totalCents < 0) {
            throw new IllegalArgumentException("totalCents must not be negative");
        }
        return writes.execute(database -> new CreatedOrder(store.insert(userId, totalCents), database));
    }

    /**
     * Finds an order on the active database.
     *
     * @param id the order id
     * @return the order, or empty
     */
    public Optional<Order> find(long id) {
        return store.find(id);
    }

    /**
     * Counts the orders on the active database.
     *
     * @return the number of rows
     */
    public long count() {
        return store.count();
    }

    /**
     * Result of creating an order.
     *
     * @param id       the generated id
     * @param database the database the row was written to
     */
    public record CreatedOrder(long id, Database database) {
    }
}
