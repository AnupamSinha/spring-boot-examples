package com.anupam.listennotify.listen;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Runs a {@link ListenerLoop} on its own platform thread for the life of the application context and
 * stops it on shutdown. A platform thread is used because the pgjdbc read blocks on a socket for
 * the whole life of the process.
 *
 * @author Anupam
 */
public class ListenerLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ListenerLifecycle.class);
    private static final long JOIN_MILLIS = 5_000;

    private final ListenerLoop loop;
    private Thread thread;

    /**
     * Creates the lifecycle.
     *
     * @param loop loop to run
     */
    public ListenerLifecycle(ListenerLoop loop) {
        this.loop = loop;
    }

    @Override
    public synchronized void start() {
        if (thread != null) {
            return;
        }
        thread = new Thread(loop, "pg-listen");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public synchronized void stop() {
        if (thread == null) {
            return;
        }
        loop.stop();
        thread.interrupt();
        try {
            thread.join(JOIN_MILLIS);
            if (thread.isAlive()) {
                log.warn("Listener thread did not stop within {} ms", JOIN_MILLIS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        thread = null;
    }

    @Override
    public synchronized boolean isRunning() {
        return thread != null;
    }
}
