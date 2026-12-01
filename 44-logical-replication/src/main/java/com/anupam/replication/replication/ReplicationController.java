package com.anupam.replication.replication;

import com.anupam.replication.config.ReplicationProperties;
import com.anupam.replication.routing.Database;
import java.util.Locale;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Reports replication lag as seen from the publishing database. */
@RestController
@RequestMapping("/api/replication")
public class ReplicationController {

    private final LagService lagService;
    private final ReplicationProperties properties;

    /**
     * Creates the controller.
     *
     * @param lagService builds the reports
     * @param properties lab settings (default slot names)
     */
    public ReplicationController(LagService lagService, ReplicationProperties properties) {
        this.lagService = lagService;
        this.properties = properties;
    }

    /**
     * Reports one slot on one publisher. By default it reports the forward slot on the SOURCE. Pass
     * {@code publisher=TARGET} to see the reverse slot that the rollback path uses.
     *
     * @param publisher SOURCE or TARGET, default SOURCE
     * @param slot      slot name; defaults to the forward slot for SOURCE and the reverse slot for TARGET
     * @return slot reading and verdict
     */
    @GetMapping("/lag")
    public LagReport lag(@RequestParam(defaultValue = "SOURCE") String publisher,
                         @RequestParam(required = false) String slot) {
        Database database = Database.valueOf(publisher.trim().toUpperCase(Locale.ROOT));
        String slotName = slot != null && !slot.isBlank() ? slot
                : database == Database.SOURCE ? properties.forwardSlot() : properties.reverseSlot();
        return lagService.report(database, slotName);
    }
}
