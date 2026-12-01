package com.anupam.pg17.web;

import com.anupam.pg17.bulk.BulkLoadException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps validation and bulk-load failures to JSON error responses.
 *
 * @author Anupam
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    /**
     * Maps a rejected request to 400.
     *
     * @param e validation failure
     * @return error body
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", String.valueOf(e.getMessage())));
    }

    /**
     * Maps a COPY rejected by PostgreSQL to 422.
     *
     * @param e bulk load failure
     * @return error body
     */
    @ExceptionHandler(BulkLoadException.class)
    public ResponseEntity<Map<String, String>> unprocessable(BulkLoadException e) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(Map.of("error", String.valueOf(e.getMessage())));
    }
}
