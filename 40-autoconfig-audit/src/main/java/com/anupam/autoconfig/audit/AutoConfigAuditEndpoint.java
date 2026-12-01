package com.anupam.autoconfig.audit;

import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;

/**
 * Actuator endpoint {@code /actuator/autoconfigaudit}: counts and names of positive and negative
 * auto-configuration matches, user exclusions, and bean definitions per package.
 * <p>
 * Expose it with {@code management.endpoints.web.exposure.include=autoconfigaudit}.
 * </p>
 *
 * @author Anupam
 */
@Component
@Endpoint(id = "autoconfigaudit")
public class AutoConfigAuditEndpoint {

    /** Number of packages listed in the endpoint response. */
    static final int TOP_PACKAGES = 15;

    private final AutoConfigAuditService service;

    /**
     * Creates the endpoint.
     *
     * @param service audit service
     */
    public AutoConfigAuditEndpoint(AutoConfigAuditService service) {
        this.service = service;
    }

    /**
     * Returns the audit summary.
     *
     * @return the summary of the conditions report and the bean definitions
     */
    @ReadOperation
    public AutoConfigAuditService.AuditSummary summary() {
        return service.summarize(TOP_PACKAGES);
    }
}
