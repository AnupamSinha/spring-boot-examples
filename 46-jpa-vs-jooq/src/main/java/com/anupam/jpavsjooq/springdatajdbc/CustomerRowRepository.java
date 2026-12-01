package com.anupam.jpavsjooq.springdatajdbc;

import org.springframework.data.repository.ListCrudRepository;

/**
 * Spring Data JDBC repository for customers.
 *
 * @author Anupam
 */
public interface CustomerRowRepository extends ListCrudRepository<CustomerRow, Long> {
}
