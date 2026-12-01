package com.anupam.clickhouse.event;

import com.anupam.clickhouse.ingest.BatchingEventWriter;
import com.anupam.clickhouse.ingest.WriterStats;
import jakarta.validation.Valid;
import java.time.Clock;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Event ingestion endpoint. Accepted events are buffered and written to ClickHouse in batches, so
 * a 202 response means "queued", not "stored".
 */
@RestController
@RequestMapping("/api/events")
public class EventController {

    private final BatchingEventWriter writer;
    private final Clock clock;

    /** Creates the controller. */
    public EventController(BatchingEventWriter writer, Clock clock) {
        this.writer = writer;
        this.clock = clock;
    }

    /** Queues one event. Returns 202 with the event id, or 503 when the buffer is full. */
    @PostMapping
    public ResponseEntity<Map<String, Object>> ingest(@Valid @RequestBody EventRequest request) {
        Event event = request.toEvent(clock);
        writer.offer(event);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("eventId", event.eventId()));
    }

    /** Returns the writer counters. */
    @GetMapping("/stats")
    public WriterStats stats() {
        return writer.stats();
    }
}
