package com.anupam.taskqueue.core;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Maps task type names to handlers. A task can only run code that was registered here at startup.
 *
 * @author Anupam
 */
public class TaskRegistry {

    private final Map<String, TaskHandler<?>> handlers = new HashMap<>();
    private final TaskCodec codec;

    /**
     * Creates the registry.
     *
     * @param handlers all handlers; two handlers with the same type are an error
     * @param codec    payload converter
     */
    public TaskRegistry(List<TaskHandler<?>> handlers, TaskCodec codec) {
        this.codec = codec;
        for (TaskHandler<?> handler : handlers) {
            if (this.handlers.putIfAbsent(handler.type(), handler) != null) {
                throw new IllegalStateException("Duplicate task handler for type " + handler.type());
            }
        }
    }

    /**
     * Whether a handler exists for the type.
     *
     * @param type task type
     * @return true if registered
     */
    public boolean isRegistered(String type) {
        return handlers.containsKey(type);
    }

    /**
     * Registered type names, sorted.
     *
     * @return the type names
     */
    public Set<String> types() {
        return new TreeSet<>(handlers.keySet());
    }

    /**
     * Checks that a type is registered and that the payload converts to its payload class.
     *
     * @param type    task type
     * @param payload JSON payload
     * @throws UnknownTaskTypeException if no handler is registered
     * @throws InvalidTaskException     if the payload does not match
     */
    public void validate(String type, JsonNode payload) {
        TaskHandler<?> handler = handlers.get(type);
        if (handler == null) {
            throw new UnknownTaskTypeException(type);
        }
        codec.treeToValue(payload, handler.payloadType());
    }

    /**
     * Converts the payload and runs the handler.
     *
     * @param task    the task
     * @param context metadata for the handler
     * @throws PermanentFailureException if the type is unknown or the payload does not convert
     * @throws Exception                 whatever the handler throws
     */
    public void execute(Task task, TaskContext context) throws Exception {
        TaskHandler<?> handler = handlers.get(task.type());
        if (handler == null) {
            throw new PermanentFailureException("Unknown task type: " + task.type());
        }
        run(handler, task.payload(), context);
    }

    private <P> void run(TaskHandler<P> handler, JsonNode payload, TaskContext context) throws Exception {
        P converted;
        try {
            converted = codec.treeToValue(payload, handler.payloadType());
        } catch (InvalidTaskException e) {
            throw new PermanentFailureException(e.getMessage(), e);
        }
        handler.handle(converted, context);
    }
}
