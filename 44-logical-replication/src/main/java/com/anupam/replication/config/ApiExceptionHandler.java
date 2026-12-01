package com.anupam.replication.config;

import com.anupam.replication.cutover.WritePausedException;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps exceptions to HTTP answers for the REST endpoints. */
@RestControllerAdvice
public class ApiExceptionHandler {

    /**
     * A write waited at a closed gate until its wait ran out. Nothing was written.
     *
     * @param e the exception
     * @return 503 with Retry-After
     */
    @ExceptionHandler(WritePausedException.class)
    public ResponseEntity<Map<String, String>> paused(WritePausedException e) {
        return ResponseEntity.status(503).header(HttpHeaders.RETRY_AFTER, "1")
                .body(Map.of("error", "WRITES_PAUSED", "message", e.getMessage()));
    }

    /**
     * Invalid input.
     *
     * @param e the exception
     * @return 400
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "BAD_REQUEST", "message", e.getMessage()));
    }

    /**
     * A constraint rejected the row, for example an unknown user.
     *
     * @param e the exception
     * @return 422
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> integrity(DataIntegrityViolationException e) {
        return ResponseEntity.unprocessableEntity()
                .body(Map.of("error", "CONSTRAINT_VIOLATION", "message", "The database rejected the row"));
    }

    /**
     * The database could not be reached or the query failed.
     *
     * @param e the exception
     * @return 503
     */
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<Map<String, String>> database(DataAccessException e) {
        return ResponseEntity.status(503)
                .body(Map.of("error", "DATABASE_UNAVAILABLE", "message", "The database query failed"));
    }
}
