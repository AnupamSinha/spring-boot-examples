package com.anupam.pg17.inventory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;

/**
 * Validates shipments and applies them through {@link InventoryRepository}. Lines with the same SKU
 * are combined first (quantities added), because a single MERGE cannot touch one target row twice.
 *
 * @author Anupam
 */
@Service
public class ShipmentService {

    /** Upper bound of lines in one request, to keep the generated statement small. */
    static final int MAX_LINES = 500;
    /** Longest accepted SKU. */
    static final int MAX_SKU_LENGTH = 64;

    private final InventoryRepository repository;

    /**
     * Creates the service.
     *
     * @param repository inventory persistence
     */
    public ShipmentService(InventoryRepository repository) {
        this.repository = repository;
    }

    /**
     * Applies a shipment.
     *
     * @param request shipment lines and the prune flag
     * @return rows reported by the database and their count per action
     * @throws IllegalArgumentException if the request is empty or a line is invalid
     */
    public ShipmentResult apply(ShipmentRequest request) {
        List<ShipmentLine> lines = normalize(request);
        List<MergeRow> rows = repository.mergeShipment(lines, request.pruneEmpty());
        Map<String, Long> counts = new TreeMap<>();
        for (MergeRow row : rows) {
            counts.merge(row.action(), 1L, Long::sum);
        }
        return new ShipmentResult(rows, counts);
    }

    /**
     * Lists the inventory.
     *
     * @return all inventory rows
     */
    public List<InventoryItem> list() {
        return repository.findAll();
    }

    /**
     * Validates the request and combines lines with the same SKU, keeping the first-seen order.
     * The name of the first line for a SKU is kept.
     *
     * @param request the request
     * @return lines with distinct SKUs
     */
    static List<ShipmentLine> normalize(ShipmentRequest request) {
        if (request == null || request.lines() == null || request.lines().isEmpty()) {
            throw new IllegalArgumentException("lines must not be empty");
        }
        if (request.lines().size() > MAX_LINES) {
            throw new IllegalArgumentException("at most " + MAX_LINES + " lines are allowed");
        }
        Map<String, ShipmentLine> bySku = new LinkedHashMap<>();
        for (ShipmentLine line : request.lines()) {
            if (line == null || line.sku() == null || line.sku().isBlank()) {
                throw new IllegalArgumentException("sku must not be blank");
            }
            String sku = line.sku().trim();
            if (sku.length() > MAX_SKU_LENGTH) {
                throw new IllegalArgumentException("sku is longer than " + MAX_SKU_LENGTH + " characters");
            }
            if (line.name() == null || line.name().isBlank()) {
                throw new IllegalArgumentException("name must not be blank for sku " + sku);
            }
            if (line.quantity() < 1) {
                throw new IllegalArgumentException("quantity must be at least 1 for sku " + sku);
            }
            ShipmentLine existing = bySku.get(sku);
            if (existing == null) {
                bySku.put(sku, new ShipmentLine(sku, line.name().trim(), line.quantity()));
            } else {
                int sum;
                try {
                    sum = Math.addExact(existing.quantity(), line.quantity());
                } catch (ArithmeticException e) {
                    throw new IllegalArgumentException("quantity overflow for sku " + sku);
                }
                bySku.put(sku, new ShipmentLine(sku, existing.name(), sum));
            }
        }
        return new ArrayList<>(bySku.values());
    }
}
