package com.anupam.pg17.events;

import java.util.List;

/**
 * Persistence for {@code app_events}.
 */
public interface EventRepository {

    /**
     * Stores a JSON document.
     *
     * @param json a JSON object as text
     * @return generated id
     */
    long insert(String json);

    /**
     * Flattens the {@code items} array of all {@code order_placed} events with {@code JSON_TABLE}.
     *
     * @return one row per item, ordered by event id and position
     */
    List<OrderItemRow> findOrderItems();

    /**
     * Extracts top-level fields of all events with {@code JSON_TABLE}.
     *
     * @return one row per event, ordered by id
     */
    List<EventSummary> findSummaries();
}
