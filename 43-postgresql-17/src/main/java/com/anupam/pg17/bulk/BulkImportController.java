package com.anupam.pg17.bulk;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bulk import endpoint using {@code COPY ... ON_ERROR ignore}.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/imports")
public class BulkImportController {

    private final BulkImportService service;

    /**
     * Creates the controller.
     *
     * @param service import service
     */
    public BulkImportController(BulkImportService service) {
        this.service = service;
    }

    /**
     * Loads a CSV of orders. Rows whose values cannot be converted to the column type are skipped.
     *
     * @param csv CSV text, header {@code order_id,customer_id,total,status}
     * @return rows loaded and server notices
     */
    @PostMapping(value = "/orders", consumes = {"text/csv", "text/plain"})
    public ImportResult importOrders(@RequestBody String csv) {
        return service.importOrders(csv);
    }
}
