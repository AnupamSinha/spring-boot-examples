package com.anupam.redisstreams.core;

import java.util.Map;

/**
 * One stream entry: the Redis-assigned ID plus its field/value pairs.
 *
 * @param id     entry ID such as {@code 1719254321000-0}
 * @param fields field/value pairs
 * @author Anupam
 */
public record StreamEntry(String id, Map<String, String> fields) {
}
