package com.anupam.vtprod.web;

import java.sql.SQLTransientConnectionException;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps connection pool exhaustion to {@code 503 Service Unavailable} with a {@code Retry-After}
 * header, so clients back off instead of piling up.
 *
 * @author Anupam
 */
@RestControllerAdvice
public class PoolExhaustionAdvice {

    private final int retryAfterSeconds;

    /**
     * Creates the advice.
     *
     * @param retryAfterSeconds value of the {@code Retry-After} header, in seconds
     */
    public PoolExhaustionAdvice(@Value("${app.retry-after-seconds:1}") int retryAfterSeconds) {
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /**
     * Handles failure to obtain a connection within Hikari's {@code connection-timeout}.
     *
     * @param e the exception
     * @return 503 with {@code Retry-After}
     */
    @ExceptionHandler({CannotGetJdbcConnectionException.class, SQLTransientConnectionException.class})
    public ResponseEntity<Map<String, String>> handlePoolExhausted(Exception e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds))
                .body(Map.of("error", "connection pool exhausted, retry later"));
    }
}
