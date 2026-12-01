package com.anupam.jpavsjooq.jpa;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * JPA mapping of the {@code customers} table.
 *
 * @author Anupam
 */
@Entity
@Table(name = "customers")
public class CustomerEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String email;

    private String name;

    /** Required by JPA. */
    protected CustomerEntity() {
    }

    /**
     * Returns the id.
     *
     * @return the customer id
     */
    public Long getId() {
        return id;
    }

    /**
     * Returns the email.
     *
     * @return the customer email
     */
    public String getEmail() {
        return email;
    }

    /**
     * Returns the name.
     *
     * @return the customer name
     */
    public String getName() {
        return name;
    }
}
