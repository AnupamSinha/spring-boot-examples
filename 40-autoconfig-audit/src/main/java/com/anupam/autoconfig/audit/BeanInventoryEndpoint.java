package com.anupam.autoconfig.audit;

import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;

/**
 * Actuator endpoint {@code /actuator/beaninventory}: bean definitions grouped by defining class and
 * classified as application, auto-configuration or other.
 * <p>
 * The classification is a heuristic; see {@link BeanInventoryService} for how it is derived and
 * where it can be wrong.
 * </p>
 *
 * @author Anupam
 */
@Component
@Endpoint(id = "beaninventory")
public class BeanInventoryEndpoint {

    private final BeanInventoryService service;

    /**
     * Creates the endpoint.
     *
     * @param service inventory service
     */
    public BeanInventoryEndpoint(BeanInventoryService service) {
        this.service = service;
    }

    /**
     * Returns the bean inventory.
     *
     * @return totals per category and beans grouped by defining class
     */
    @ReadOperation
    public BeanInventoryService.Inventory inventory() {
        return service.inventory();
    }
}
