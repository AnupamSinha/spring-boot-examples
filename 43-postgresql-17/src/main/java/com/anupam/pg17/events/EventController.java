package com.anupam.pg17.events;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stores JSON events in a {@code jsonb} column and queries them with {@code JSON_TABLE}.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventService service;

    /**
     * Creates the controller.
     *
     * @param service event service
     */
    public EventController(EventService service) {
        this.service = service;
    }

    /**
     * Stores an event.
     *
     * @param body JSON object
     * @return the generated id
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> create(@RequestBody String body) {
        return Map.of("id", service.record(body));
    }

    /**
     * Returns one row per item of every {@code order_placed} event.
     *
     * @return flattened items
     */
    @GetMapping("/items")
    public List<OrderItemRow> items() {
        return service.items();
    }

    /**
     * Returns the top-level fields of every event.
     *
     * @return one row per event
     */
    @GetMapping("/summary")
    public List<EventSummary> summary() {
        return service.summaries();
    }
}
