package com.anupam.replication.cutover;

import java.time.Duration;

/** Waiting abstraction so tests can run polling loops without real delays. */
public interface Sleeper {

    /** Sleeps on the current thread. */
    Sleeper SYSTEM = duration -> Thread.sleep(duration);

    /**
     * Waits for the given time.
     *
     * @param duration how long to wait
     * @throws InterruptedException if the thread is interrupted
     */
    void sleep(Duration duration) throws InterruptedException;
}
