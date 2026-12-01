package com.anupam.listennotify.listen;

import java.time.Duration;

/**
 * Sleeping abstraction so tests can run the reconnect loop without waiting.
 *
 * @author Anupam
 */
@FunctionalInterface
public interface Sleeper {

    /**
     * Sleeper that calls {@link Thread#sleep(java.time.Duration)}.
     */
    Sleeper SYSTEM = Thread::sleep;

    /**
     * Sleeps for the given duration.
     *
     * @param duration how long to sleep
     * @throws InterruptedException if the thread is interrupted
     */
    void sleep(Duration duration) throws InterruptedException;
}
