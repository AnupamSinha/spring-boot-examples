package com.anupam.taskqueue.config;

import com.anupam.taskqueue.core.TaskBroker;
import com.anupam.taskqueue.core.TaskWorkerPool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Starts the worker pool plus two periodic jobs (promote due delayed tasks, reclaim expired leases)
 * and stops them on shutdown. On stop it first halts the periodic jobs, then waits up to
 * {@code task-queue.shutdown-timeout} for running tasks. It has a high lifecycle phase, so it stops
 * before the Redis connection factory.
 *
 * @author Anupam
 */
public class TaskQueueRunner implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(TaskQueueRunner.class);

    private final TaskWorkerPool pool;
    private final TaskBroker broker;
    private final TaskQueueProperties props;
    private ScheduledExecutorService scheduler;
    private volatile boolean running;

    /**
     * Creates the runner.
     *
     * @param pool   worker pool
     * @param broker task storage
     * @param props  settings
     */
    public TaskQueueRunner(TaskWorkerPool pool, TaskBroker broker, TaskQueueProperties props) {
        this.pool = pool;
        this.broker = broker;
        this.props = props;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "task-queue-maintenance");
            t.setDaemon(true);
            return t;
        });
        // Exceptions are caught inside each job: an uncaught one would cancel the schedule.
        scheduler.scheduleWithFixedDelay(this::promote, 0, props.promoteInterval().toMillis(),
                TimeUnit.MILLISECONDS);
        scheduler.scheduleWithFixedDelay(this::reap, 0, props.reapInterval().toMillis(), TimeUnit.MILLISECONDS);
        pool.start();
        running = true;
    }

    private void promote() {
        try {
            int n = broker.promoteDue();
            if (n > 0) {
                log.info("Promoted {} delayed task(s)", n);
            }
        } catch (RuntimeException e) {
            log.error("Promote failed", e);
        }
    }

    private void reap() {
        try {
            List<String> ids = broker.reclaimExpired();
            if (!ids.isEmpty()) {
                log.warn("Reclaimed {} task(s) with expired leases: {}", ids.size(), ids);
            }
        } catch (RuntimeException e) {
            log.error("Reap failed", e);
        }
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        scheduler.shutdownNow();
        pool.stop(props.shutdownTimeout());
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
