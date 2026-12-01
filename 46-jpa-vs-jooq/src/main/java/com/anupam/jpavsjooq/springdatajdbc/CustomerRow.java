package com.anupam.jpavsjooq.springdatajdbc;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/**
 * Spring Data JDBC aggregate for the {@code customers} table. Orders reference customers by id
 * only, because aggregates never hold another aggregate directly.
 *
 * @param id    customer id
 * @param email customer email
 * @param name  customer name
 * @author Anupam
 */
@Table("customers")
public record CustomerRow(@Id Long id, String email, String name) {
}
