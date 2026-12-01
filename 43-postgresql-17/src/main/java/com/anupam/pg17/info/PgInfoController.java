package com.anupam.pg17.info;

import java.util.List;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * UUID inspection and monitoring views new in PostgreSQL 17.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/pg")
public class PgInfoController {

    private static final Pattern UUID_TEXT = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private final PgInfoRepository repository;

    /**
     * Creates the controller.
     *
     * @param repository system view access
     */
    public PgInfoController(PgInfoRepository repository) {
        this.repository = repository;
    }

    /**
     * Returns the version and embedded timestamp of a UUID.
     *
     * @param value UUID in the 8-4-4-4-12 hexadecimal form
     * @return version and timestamp (null where PostgreSQL returns NULL)
     * @throws IllegalArgumentException if the value is not in the 8-4-4-4-12 form
     */
    @GetMapping("/uuid")
    public UuidInfo uuid(@RequestParam("value") String value) {
        if (value == null || !UUID_TEXT.matcher(value).matches()) {
            throw new IllegalArgumentException("value must be a UUID such as 123e4567-e89b-12d3-a456-426614174000");
        }
        return repository.inspectUuid(value);
    }

    /**
     * Returns checkpointer statistics from {@code pg_stat_checkpointer}.
     *
     * @return statistics row
     */
    @GetMapping("/checkpointer")
    public CheckpointerStats checkpointer() {
        return repository.checkpointer();
    }

    /**
     * Returns wait event descriptions from {@code pg_wait_events}.
     *
     * @param name optional exact wait event name, for example {@code ClientRead}
     * @return matching rows
     */
    @GetMapping("/wait-events")
    public List<WaitEvent> waitEvents(@RequestParam(value = "name", required = false) String name) {
        return repository.waitEvents(name);
    }
}
