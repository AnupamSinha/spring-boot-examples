package com.anupam.redisstreams.web;

import com.anupam.redisstreams.config.StreamProperties;
import com.anupam.redisstreams.core.PendingEntry;
import com.anupam.redisstreams.core.PendingSummary;
import com.anupam.redisstreams.core.StreamEntry;
import com.anupam.redisstreams.core.StreamOps;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Read-only inspection of the stream, its pending entries and the dead-letter stream.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/stream")
public class StreamController {

    private static final int MAX_LIMIT = 100;

    private final StreamOps ops;
    private final StreamProperties props;

    /**
     * Creates the controller.
     *
     * @param ops   stream operations
     * @param props settings
     */
    public StreamController(StreamOps ops, StreamProperties props) {
        this.ops = ops;
        this.props = props;
    }

    /**
     * Stream status.
     *
     * @param stream           stream key
     * @param group            group name
     * @param length           XLEN of the stream
     * @param deadLetterLength XLEN of the dead-letter stream
     * @param pending          XPENDING summary for the group
     */
    public record Status(String stream, String group, long length, long deadLetterLength, PendingSummary pending) {
    }

    /**
     * Returns stream length, dead-letter length and the pending summary.
     *
     * @return the status
     */
    @GetMapping
    public Status status() {
        return new Status(props.key(), props.group(), ops.length(props.key()),
                ops.length(props.deadLetterKey()), ops.pendingSummary(props.key(), props.group()));
    }

    /**
     * Returns pending entries with idle time and delivery count.
     *
     * @param limit maximum rows, capped at 100
     * @return pending rows
     */
    @GetMapping("/pending")
    public List<PendingEntry> pending(@RequestParam(defaultValue = "20") int limit) {
        return ops.pendingDetails(props.key(), props.group(), clamp(limit));
    }

    /**
     * Returns the oldest entries of the dead-letter stream.
     *
     * @param limit maximum entries, capped at 100
     * @return dead-letter entries
     */
    @GetMapping("/dead-letter")
    public List<StreamEntry> deadLetters(@RequestParam(defaultValue = "20") int limit) {
        return ops.range(props.deadLetterKey(), clamp(limit));
    }

    private static int clamp(int limit) {
        return Math.max(1, Math.min(limit, MAX_LIMIT));
    }
}
