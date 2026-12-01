package com.anupam.agent.llm;

import java.time.Duration;

/** Abstraction over sleeping so retry backoff can be tested without waiting. */
@FunctionalInterface
public interface Sleeper {

    /** Blocks for the given duration. */
    void sleep(Duration duration) throws InterruptedException;
}
