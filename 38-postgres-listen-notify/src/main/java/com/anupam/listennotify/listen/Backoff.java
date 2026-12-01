package com.anupam.listennotify.listen;

import java.time.Duration;

/**
 * Exponential reconnect delay: starts at the initial value, doubles on every call, and stays at
 * the maximum. {@link #reset()} returns to the initial value after a successful connection.
 * Not thread safe; used only by the listener thread.
 *
 * @author Anupam
 */
public class Backoff {

    private final Duration initial;
    private final Duration max;
    private Duration next;

    /**
     * Creates a backoff.
     *
     * @param initial first delay, must be positive
     * @param max     upper bound, must not be smaller than {@code initial}
     */
    public Backoff(Duration initial, Duration max) {
        if (initial.isNegative() || initial.isZero() || max.compareTo(initial) < 0) {
            throw new IllegalArgumentException("Need 0 < initial <= max");
        }
        this.initial = initial;
        this.max = max;
        this.next = initial;
    }

    /**
     * Returns the delay to wait now and advances the sequence.
     *
     * @return the delay
     */
    public Duration nextDelay() {
        Duration current = next;
        Duration doubled = current.multipliedBy(2);
        next = doubled.compareTo(max) > 0 ? max : doubled;
        return current;
    }

    /**
     * Restarts the sequence at the initial delay.
     */
    public void reset() {
        next = initial;
    }
}
