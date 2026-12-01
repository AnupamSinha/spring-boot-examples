package com.anupam.redisstreams.core;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Test double for {@link ProcessedStore}.
 *
 * @author Anupam
 */
public class InMemoryProcessedStore implements ProcessedStore {

    private final Set<String> keys = ConcurrentHashMap.newKeySet();

    @Override
    public boolean isProcessed(String key) {
        return keys.contains(key);
    }

    @Override
    public void markProcessed(String key) {
        keys.add(key);
    }
}
