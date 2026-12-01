package com.anupam.autoconfig.product;

import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Builds a small catalogue report. Used by the lazy-initialization test: the bean is only
 * needed by {@link ProductController#report()}, so with
 * {@code spring.main.lazy-initialization=true} it is not created until that endpoint is called.
 *
 * @author Anupam
 */
@Service
public class ProductReportService {

    private final ProductRepository repository;

    /**
     * Creates the service.
     *
     * @param repository product repository
     */
    public ProductReportService(ProductRepository repository) {
        this.repository = repository;
    }

    /**
     * Summarises the catalogue.
     *
     * @return the product count and the total price of all products in cents
     */
    public Map<String, Object> report() {
        long total = repository.findAll().stream().mapToLong(Product::getPriceCents).sum();
        return Map.of("productCount", repository.count(), "totalPriceCents", total);
    }
}
