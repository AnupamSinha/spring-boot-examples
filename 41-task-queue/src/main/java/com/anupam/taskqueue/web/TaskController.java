package com.anupam.taskqueue.web;

import com.anupam.taskqueue.core.DeadLetter;
import com.anupam.taskqueue.core.EnqueueOptions;
import com.anupam.taskqueue.core.EnqueueResult;
import com.anupam.taskqueue.core.InvalidTaskException;
import com.anupam.taskqueue.core.QueueStats;
import com.anupam.taskqueue.core.TaskBroker;
import com.anupam.taskqueue.core.TaskProducer;
import com.anupam.taskqueue.core.TaskRegistry;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * REST API to enqueue tasks and inspect the queues.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private static final int MAX_DEAD_LETTERS = 200;

    private final TaskProducer producer;
    private final TaskBroker broker;
    private final TaskRegistry registry;

    /**
     * Creates the controller.
     *
     * @param producer submits tasks
     * @param broker   reads queue state
     * @param registry known task types
     */
    public TaskController(TaskProducer producer, TaskBroker broker, TaskRegistry registry) {
        this.producer = producer;
        this.broker = broker;
        this.registry = registry;
    }

    /**
     * Enqueues a task. Returns 202 for a new task and 200 when the {@code Idempotency-Key} was seen
     * before (the response then carries the id of the earlier task).
     *
     * @param request        the task
     * @param idempotencyKey optional header; repeats with the same key are dropped
     * @return task id and duplicate flag
     */
    @PostMapping
    public ResponseEntity<Map<String, Object>> enqueue(
            @RequestBody EnqueueRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        Duration delay = null;
        if (request.delaySeconds() != null) {
            if (request.delaySeconds() < 0) {
                throw new InvalidTaskException("delaySeconds must not be negative");
            }
            delay = Duration.ofSeconds(request.delaySeconds());
        }
        EnqueueResult result = producer.enqueue(request.type(), request.payload(),
                new EnqueueOptions(request.priority(), request.maxAttempts(), delay, idempotencyKey));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("taskId", result.taskId());
        body.put("duplicate", result.duplicate());
        return ResponseEntity.status(result.duplicate() ? HttpStatus.OK : HttpStatus.ACCEPTED).body(body);
    }

    /**
     * Queue depths.
     *
     * @return ready (by priority), processing, delayed and dead-letter counts
     */
    @GetMapping("/stats")
    public Map<String, Object> stats() {
        QueueStats s = broker.stats();
        Map<String, Object> ready = new LinkedHashMap<>();
        ready.put("high", s.high());
        ready.put("normal", s.normal());
        ready.put("low", s.low());
        ready.put("total", s.ready());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ready", ready);
        body.put("processing", s.processing());
        body.put("delayed", s.delayed());
        body.put("deadLetter", s.deadLetter());
        return body;
    }

    /**
     * Registered task types.
     *
     * @return sorted type names
     */
    @GetMapping("/types")
    public Set<String> types() {
        return registry.types();
    }

    /**
     * Dead-lettered tasks, newest first.
     *
     * @param limit maximum entries, 1 to 200
     * @return the entries
     */
    @GetMapping("/dead-letter")
    public List<DeadLetter> deadLetters(@RequestParam(defaultValue = "50") int limit) {
        return broker.deadLetters(Math.max(1, Math.min(limit, MAX_DEAD_LETTERS)));
    }

    /**
     * Moves a dead-lettered task back to its ready queue with a fresh attempt counter.
     *
     * @param taskId task id
     * @return 204 on success, 404 if there is no such dead letter
     */
    @PostMapping("/dead-letter/{taskId}/requeue")
    public ResponseEntity<Void> requeue(@PathVariable String taskId) {
        return broker.requeueDeadLetter(taskId)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }
}
