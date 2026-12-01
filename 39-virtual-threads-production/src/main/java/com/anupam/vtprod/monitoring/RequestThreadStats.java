package com.anupam.vtprod.monitoring;

import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/**
 * Counts requests by the kind of thread that handled them, and the requests currently in flight on
 * virtual threads, and publishes them as Micrometer meters.
 *
 * <p>The JDK has no supported API for counting live virtual threads: {@code Thread.getAllStackTraces()}
 * and {@code ThreadMXBean} only see platform threads. These application-level counters are what can
 * be measured with supported APIs.
 *
 * @author Anupam
 */
@Component
public class RequestThreadStats implements MeterBinder {

    private final AtomicLong virtualTotal = new AtomicLong();
    private final AtomicLong platformTotal = new AtomicLong();
    private final AtomicLong virtualInFlight = new AtomicLong();

    /**
     * Records the start of a request on the current thread.
     *
     * @return {@code true} if the current thread is virtual
     */
    public boolean requestStarted() {
        boolean virtual = Thread.currentThread().isVirtual();
        if (virtual) {
            virtualTotal.incrementAndGet();
            virtualInFlight.incrementAndGet();
        } else {
            platformTotal.incrementAndGet();
        }
        return virtual;
    }

    /**
     * Records the end of a request.
     *
     * @param virtual the value returned by {@link #requestStarted()}
     */
    public void requestFinished(boolean virtual) {
        if (virtual) {
            virtualInFlight.decrementAndGet();
        }
    }

    /**
     * Returns requests handled on virtual threads.
     *
     * @return the total
     */
    public long virtualTotal() {
        return virtualTotal.get();
    }

    /**
     * Returns requests handled on platform threads.
     *
     * @return the total
     */
    public long platformTotal() {
        return platformTotal.get();
    }

    /**
     * Returns requests currently running on virtual threads.
     *
     * @return the in-flight count
     */
    public long virtualInFlight() {
        return virtualInFlight.get();
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        FunctionCounter.builder("vtprod.requests", virtualTotal, AtomicLong::get)
                .tag("thread.type", "virtual").register(registry);
        FunctionCounter.builder("vtprod.requests", platformTotal, AtomicLong::get)
                .tag("thread.type", "platform").register(registry);
        Gauge.builder("vtprod.requests.inflight", virtualInFlight, AtomicLong::get)
                .tag("thread.type", "virtual").register(registry);
    }
}
