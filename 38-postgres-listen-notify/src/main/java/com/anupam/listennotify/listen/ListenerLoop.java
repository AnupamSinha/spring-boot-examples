package com.anupam.listennotify.listen;

import java.time.Duration;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The listener loop. It opens a {@link NotificationSource}, runs a catch-up (after LISTEN is in
 * place, so nothing is missed in between), then polls for notifications until stopped. Any failure
 * closes the source, waits with exponential backoff, and starts over with a fresh source and a new
 * catch-up from the last seen id.
 *
 * @author Anupam
 */
public class ListenerLoop implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(ListenerLoop.class);

    private final Supplier<NotificationSource> sourceFactory;
    private final NotificationDispatcher dispatcher;
    private final Backoff backoff;
    private final Sleeper sleeper;
    private final Duration pollTimeout;
    private volatile boolean running = true;
    private volatile boolean listening;

    /**
     * Creates the loop.
     *
     * @param sourceFactory creates a new, unopened source for every connection attempt
     * @param dispatcher    handles payloads and catch-up
     * @param backoff       reconnect delays
     * @param sleeper       used to wait between attempts
     * @param pollTimeout   how long each poll blocks; also bounds how fast {@link #stop()} takes effect
     */
    public ListenerLoop(Supplier<NotificationSource> sourceFactory, NotificationDispatcher dispatcher,
                        Backoff backoff, Sleeper sleeper, Duration pollTimeout) {
        this.sourceFactory = sourceFactory;
        this.dispatcher = dispatcher;
        this.backoff = backoff;
        this.sleeper = sleeper;
        this.pollTimeout = pollTimeout;
    }

    @Override
    public void run() {
        while (running) {
            NotificationSource source = null;
            try {
                source = sourceFactory.get();
                source.open();
                int caught = dispatcher.catchUp();
                if (caught > 0) {
                    log.info("Caught up {} notification(s) missed while disconnected", caught);
                }
                backoff.reset();
                listening = true;
                while (running) {
                    for (String payload : source.poll(pollTimeout)) {
                        dispatcher.onPayload(payload);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                if (running) {
                    log.warn("Listener connection failed: {}", e.toString());
                }
            } finally {
                listening = false;
                if (source != null) {
                    source.close();
                }
            }
            if (!running) {
                break;
            }
            Duration delay = backoff.nextDelay();
            log.info("Reconnecting in {} ms", delay.toMillis());
            try {
                sleeper.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    /**
     * Asks the loop to finish. It exits after the current poll returns.
     */
    public void stop() {
        running = false;
    }

    /**
     * Tells whether a source is currently open, subscribed and caught up.
     *
     * @return true while listening
     */
    public boolean isListening() {
        return listening;
    }
}
