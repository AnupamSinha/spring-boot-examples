package com.anupam.agent.support;

import com.anupam.agent.llm.Sleeper;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** A {@link Sleeper} that never sleeps and remembers the requested delays. */
public class RecordingSleeper implements Sleeper {

    private final List<Duration> delays = new CopyOnWriteArrayList<>();

    @Override
    public void sleep(Duration duration) {
        delays.add(duration);
    }

    /** Delays requested so far. */
    public List<Duration> delays() {
        return List.copyOf(delays);
    }

    /** Forgets recorded delays. */
    public void reset() {
        delays.clear();
    }
}
