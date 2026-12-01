package com.anupam.replication.cutover;

import com.anupam.replication.routing.Database;
import java.time.Duration;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Admission control for writes during a database switch, and the owner of "which database is active".
 *
 * <p>Every write takes a {@link WritePermit} first. While the gate is open the permit names the active
 * database. After {@link #close()}, new writes wait (up to their own timeout) and {@link #awaitDrained} waits
 * for the writes already admitted. {@link #switchTo} only works while the gate is closed and nothing is in
 * flight, so a write can never start on one database and finish on the other, and no write is admitted
 * between "the old database stopped receiving writes" and "the new one is active".
 */
public final class WriteGate {

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition changed = lock.newCondition();
    private volatile Database active;
    private boolean open = true;
    private int inFlight;

    /**
     * Creates an open gate.
     *
     * @param initialActive the database that is active at start
     */
    public WriteGate(Database initialActive) {
        this.active = initialActive;
    }

    /**
     * Returns the active database. Reads use this without taking a permit.
     *
     * @return the active database
     */
    public Database active() {
        return active;
    }

    /**
     * Admits a write. Blocks while the gate is closed, up to maxWait.
     *
     * @param maxWait the longest the caller is willing to wait for the gate to open
     * @return a permit naming the database to write to; close it when the write is done
     * @throws WritePausedException if the gate stayed closed for the whole wait
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public WritePermit enter(Duration maxWait) throws InterruptedException {
        long nanos = maxWait.toNanos();
        lock.lockInterruptibly();
        try {
            while (!open) {
                if (nanos <= 0L) {
                    throw new WritePausedException("Writes are paused for a database switch; retry shortly");
                }
                nanos = changed.awaitNanos(nanos);
            }
            inFlight++;
            return new WritePermit(this, active);
        } finally {
            lock.unlock();
        }
    }

    void release() {
        lock.lock();
        try {
            inFlight--;
            if (inFlight == 0) {
                changed.signalAll();
            }
        } finally {
            lock.unlock();
        }
    }

    /** Stops admitting new writes. Writes already admitted keep running. */
    public void close() {
        lock.lock();
        try {
            open = false;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Waits until no admitted write is in flight.
     *
     * @param timeout the longest to wait
     * @return true if the gate drained, false on timeout
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public boolean awaitDrained(Duration timeout) throws InterruptedException {
        long nanos = timeout.toNanos();
        lock.lockInterruptibly();
        try {
            while (inFlight > 0) {
                if (nanos <= 0L) {
                    return false;
                }
                nanos = changed.awaitNanos(nanos);
            }
            return true;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Changes the active database. Allowed only while the gate is closed and no write is in flight.
     *
     * @param next the database to make active
     * @throws IllegalStateException if the gate is open or a write is still in flight
     */
    public void switchTo(Database next) {
        lock.lock();
        try {
            if (open) {
                throw new IllegalStateException("Cannot switch while the write gate is open");
            }
            if (inFlight > 0) {
                throw new IllegalStateException("Cannot switch with " + inFlight + " write(s) in flight");
            }
            active = next;
        } finally {
            lock.unlock();
        }
    }

    /** Admits writes again and wakes every waiting writer. */
    public void open() {
        lock.lock();
        try {
            open = true;
            changed.signalAll();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Returns whether new writes are being admitted.
     *
     * @return true if open
     */
    public boolean isOpen() {
        lock.lock();
        try {
            return open;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Returns the number of admitted writes that have not finished.
     *
     * @return writes in flight
     */
    public int inFlight() {
        lock.lock();
        try {
            return inFlight;
        } finally {
            lock.unlock();
        }
    }
}
