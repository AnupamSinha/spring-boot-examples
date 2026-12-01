package com.anupam.autoconfig.product;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data repository for {@link Product}.
 *
 * @author Anupam
 */
public interface ProductRepository extends JpaRepository<Product, Long> {
}
