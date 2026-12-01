package com.anupam.jpavsjooq.springdatajdbc;

import org.springframework.data.repository.ListCrudRepository;

/**
 * Read-only use of the order aggregate that includes its items.
 *
 * @author Anupam
 */
public interface OrderWithItemsRepository extends ListCrudRepository<OrderWithItems, Long> {
}
