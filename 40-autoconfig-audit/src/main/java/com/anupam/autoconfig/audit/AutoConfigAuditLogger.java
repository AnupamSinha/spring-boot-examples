package com.anupam.autoconfig.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Logs a short auto-configuration audit once the application is ready. Works without actuator.
 *
 * @author Anupam
 */
@Component
public class AutoConfigAuditLogger implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(AutoConfigAuditLogger.class);

    private static final int TOP_PACKAGES = 10;

    private final AutoConfigAuditService service;
    private final BeanInventoryService inventoryService;

    /**
     * Creates the logger.
     *
     * @param service          audit service
     * @param inventoryService bean inventory service
     */
    public AutoConfigAuditLogger(AutoConfigAuditService service, BeanInventoryService inventoryService) {
        this.service = service;
        this.inventoryService = inventoryService;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        AutoConfigAuditService.AuditSummary summary = service.summarize(TOP_PACKAGES);
        log.info("Bean definitions: {}", summary.beanDefinitionCount());
        log.info("Auto-configuration matches: {} positive, {} negative, {} excluded",
                summary.positiveMatchCount(), summary.negativeMatchCount(), summary.exclusions().size());
        summary.exclusions().forEach(name -> log.info("  excluded: {}", name));
        for (Map.Entry<String, Long> entry : summary.beansByPackage().entrySet()) {
            log.info("  {} -> {} beans", entry.getKey(), entry.getValue());
        }
        log.info("Bean definitions by category (heuristic): {}", inventoryService.inventory().totals());
    }
}
