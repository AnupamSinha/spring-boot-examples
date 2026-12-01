package com.anupam.vtprod.pinning;

import java.time.Duration;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Two equivalent critical sections that block while holding a lock: one guarded by a
 * {@code synchronized} block, one by a {@link ReentrantLock}.
 *
 * <p>On JDK 21 to 23 a virtual thread that blocks inside {@code synchronized} stays pinned to its
 * carrier thread. From JDK 24 (JEP 491) it can unmount. The {@code ReentrantLock} variant does not
 * pin on any version. The blocking call is simulated with {@link Thread#sleep(Duration)}.
 *
 * @author Anupam
 */
public class PinningDemo {

    private final Object monitor = new Object();
    private final ReentrantLock lock = new ReentrantLock();
    private final Duration blockFor;

    /**
     * Creates the demo.
     *
     * @param blockFor how long the simulated blocking call lasts
     */
    public PinningDemo(Duration blockFor) {
        this.blockFor = blockFor;
    }

    /**
     * Blocks inside a {@code synchronized} block.
     */
    public void blockInsideSynchronized() {
        synchronized (monitor) {
            blockingCall();
        }
    }

    /**
     * Blocks while holding a {@link ReentrantLock}.
     */
    public void blockInsideReentrantLock() {
        lock.lock();
        try {
            blockingCall();
        } finally {
            lock.unlock();
        }
    }

    private void blockingCall() {
        try {
            Thread.sleep(blockFor);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
