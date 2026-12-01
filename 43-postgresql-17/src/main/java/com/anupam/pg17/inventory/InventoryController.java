package com.anupam.pg17.inventory;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Upsert-with-audit endpoint built on {@code MERGE ... RETURNING}.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private final ShipmentService service;

    /**
     * Creates the controller.
     *
     * @param service shipment service
     */
    public InventoryController(ShipmentService service) {
        this.service = service;
    }

    /**
     * Applies a shipment and reports what happened to each row.
     *
     * @param request shipment lines
     * @return rows with their merge action, and counts per action
     */
    @PostMapping("/shipments")
    public ShipmentResult applyShipment(@RequestBody ShipmentRequest request) {
        return service.apply(request);
    }

    /**
     * Lists the inventory.
     *
     * @return all rows ordered by SKU
     */
    @GetMapping
    public List<InventoryItem> list() {
        return service.list();
    }
}
