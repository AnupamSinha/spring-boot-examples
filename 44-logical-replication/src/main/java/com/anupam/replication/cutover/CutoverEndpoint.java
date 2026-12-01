package com.anupam.replication.cutover;

import com.anupam.replication.routing.Database;
import java.util.Locale;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.WriteOperation;
import org.springframework.boot.actuate.endpoint.web.WebEndpointResponse;

/**
 * Actuator endpoint {@code /actuator/cutover}. GET reports the phase and the active database. POST with body
 * {@code {"target":"TARGET"}} runs the switch and answers when it has finished or been abandoned.
 */
@Endpoint(id = "cutover")
public class CutoverEndpoint {

    private final CutoverCoordinator coordinator;

    /**
     * Creates the endpoint.
     *
     * @param coordinator performs the switch
     */
    public CutoverEndpoint(CutoverCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    /**
     * Reports the current state.
     *
     * @return phase, active database, gate state
     */
    @ReadOperation
    public CutoverStatus status() {
        return coordinator.status();
    }

    /**
     * Switches the active database.
     *
     * @param target SOURCE or TARGET
     * @return 200 when switched, 409 when refused or abandoned (nothing changed), 400 for an unknown target
     */
    @WriteOperation
    public WebEndpointResponse<CutoverResult> switchTo(String target) {
        Database database;
        try {
            database = Database.valueOf(target.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return new WebEndpointResponse<>(
                    new CutoverResult("INVALID", "target must be SOURCE or TARGET", coordinator.status()), 400);
        }
        try {
            CutoverStatus status = coordinator.switchTo(database);
            return new WebEndpointResponse<>(new CutoverResult("SWITCHED", "active database is " + status.active(), status), 200);
        } catch (IllegalCutoverTransitionException | CutoverException e) {
            return new WebEndpointResponse<>(new CutoverResult("REFUSED", e.getMessage(), coordinator.status()), 409);
        }
    }
}
