package com.anupam.idgen.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.function.IntConsumer;

/**
 * Controllable {@link Clock} for single-threaded tests. An optional hook runs on every read
 * (before the value is returned), so a test can move time forward while a generator spins.
 *
 * @author Anupam
 */
class TestClock extends Clock {

    private volatile long millis;
    private volatile IntConsumer onRead = n -> { };
    private volatile int reads;

    TestClock(long millis) {
        this.millis = millis;
    }

    void set(long millis) {
        this.millis = millis;
    }

    void advance(long delta) {
        this.millis += delta;
    }

    int reads() {
        return reads;
    }

    /** Installs a hook that receives the 1-based total read count before each read returns. */
    void onRead(IntConsumer hook) {
        this.onRead = hook;
    }

    @Override
    public long millis() {
        reads++;
        onRead.accept(reads);
        return millis;
    }

    @Override
    public Instant instant() {
        return Instant.ofEpochMilli(millis());
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
