package com.anupam.pg17.info;

/**
 * A row of {@code pg_wait_events}.
 *
 * @param type        wait event type
 * @param name        wait event name
 * @param description what the wait event means
 */
public record WaitEvent(String type, String name, String description) {
}
