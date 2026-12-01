package com.anupam.redisstreams.core;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * A clock tests can move forward, so idle times need no sleeping.
 *
 * @author Anupam
 */
public class MutableClock extends Clock {

    private Instant now = Instant.parse("2025-01-01T00:00:00Z");

    /**
     * Moves the clock forward.
     *
     * @param by amount to add
     */
    public void advance(Duration by) {
        now = now.plus(by);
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
    public Instant instant() {
        return now;
    }
}
