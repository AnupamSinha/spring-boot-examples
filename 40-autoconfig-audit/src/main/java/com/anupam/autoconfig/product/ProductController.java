package com.anupam.autoconfig.product;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * REST endpoints for the product catalogue.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductRepository repository;
    private final ProductReportService reportService;

    /**
     * Creates the controller.
     *
     * @param repository    product repository
     * @param reportService report service
     */
    public ProductController(ProductRepository repository, ProductReportService reportService) {
        this.repository = repository;
        this.reportService = reportService;
    }

    /**
     * Lists all products.
     *
     * @return every stored product
     */
    @GetMapping
    public List<Product> list() {
        return repository.findAll();
    }

    /**
     * Creates a product.
     *
     * @param request validated request body
     * @return the stored product
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Product create(@Valid @RequestBody ProductRequest request) {
        return repository.save(new Product(request.name(), request.priceCents()));
    }

    /**
     * Returns a catalogue summary.
     *
     * @return product count and total price in cents
     */
    @GetMapping("/report")
    public Map<String, Object> report() {
        return reportService.report();
    }
}
