package com.anupam.taskqueue.core;

/**
 * Code that runs one type of task. Handlers are registered in the {@link TaskRegistry} by
 * {@link #type()}. The payload is converted to {@link #payloadType()}; nothing in a stored task
 * can name a different class or a method to call.
 *
 * <p>Handlers must be idempotent: the same task can be delivered more than once.
 *
 * @param <P> payload class
 * @author Anupam
 */
public interface TaskHandler<P> {

    /**
     * The task type this handler serves.
     *
     * @return a stable type name
     */
    String type();

    /**
     * The class the JSON payload is converted to.
     *
     * @return the payload class
     */
    Class<P> payloadType();

    /**
     * Runs the task. Any exception schedules a retry, except {@link PermanentFailureException},
     * which dead-letters the task at once.
     *
     * @param payload the converted payload
     * @param context task metadata
     * @throws Exception on failure
     */
    void handle(P payload, TaskContext context) throws Exception;
}
