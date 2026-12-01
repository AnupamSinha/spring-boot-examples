package com.anupam.taskqueue.web;

import com.anupam.taskqueue.core.Priority;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Body of {@code POST /api/tasks}.
 *
 * @param type         registered task type
 * @param payload      JSON payload for that type
 * @param priority     HIGH, NORMAL or LOW; default NORMAL
 * @param maxAttempts  total deliveries allowed; default from configuration
 * @param delaySeconds run no earlier than this many seconds from now
 * @author Anupam
 */
public record EnqueueRequest(String type, JsonNode payload, Priority priority, Integer maxAttempts,
                             Long delaySeconds) {
}
