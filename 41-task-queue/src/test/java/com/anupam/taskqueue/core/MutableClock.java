package com.anupam.taskqueue.core;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Fake clock for tests. Time moves only when the test says so.
 *
 * @author Anupam
 */
public class MutableClock extends Clock {

    private long millis;

    /**
     * Creates a clock at the given time.
     *
     * @param startMillis epoch milliseconds
     */
    public MutableClock(long startMillis) {
        this.millis = startMillis;
    }

    /**
     * Moves time forward.
     *
     * @param duration amount to add
     */
    public synchronized void advance(Duration duration) {
        millis += duration.toMillis();
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public synchronized long millis() {
        return millis;
    }

    @Override
    public Instant instant() {
        return Instant.ofEpochMilli(millis());
    }
}
