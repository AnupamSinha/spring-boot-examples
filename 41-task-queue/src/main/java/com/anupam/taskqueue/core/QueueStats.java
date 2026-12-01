package com.anupam.taskqueue.core;

/**
 * Point-in-time queue sizes. The values are read with separate commands, so they are not a
 * consistent snapshot while workers are running.
 *
 * @param high       ready tasks with HIGH priority
 * @param normal     ready tasks with NORMAL priority
 * @param low        ready tasks with LOW priority
 * @param processing tasks claimed by a worker and not yet acknowledged
 * @param delayed    tasks waiting for their run time (delayed enqueues and retries)
 * @param deadLetter tasks in the dead-letter queue
 * @author Anupam
 */
public record QueueStats(long high, long normal, long low, long processing, long delayed, long deadLetter) {

    /**
     * Total number of ready tasks.
     *
     * @return high + normal + low
     */
    public long ready() {
        return high + normal + low;
    }
}
