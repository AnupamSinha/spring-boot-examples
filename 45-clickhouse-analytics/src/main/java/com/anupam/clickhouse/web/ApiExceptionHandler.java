package com.anupam.clickhouse.web;

import com.anupam.clickhouse.ingest.BufferFullException;
import com.anupam.clickhouse.ingest.WriterClosedException;
import com.anupam.clickhouse.query.InvalidQueryException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps domain exceptions to HTTP problem responses. */
@RestControllerAdvice
public class ApiExceptionHandler {

    /** Rejected query parameter: 400. */
    @ExceptionHandler(InvalidQueryException.class)
    public ProblemDetail invalidQuery(InvalidQueryException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** Buffer full: 503 with a retry hint, so clients back off instead of piling up. */
    @ExceptionHandler(BufferFullException.class)
    public ResponseEntity<ProblemDetail> bufferFull(BufferFullException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "1")
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage()));
    }

    /** Shutting down: 503. */
    @ExceptionHandler(WriterClosedException.class)
    public ProblemDetail closed(WriterClosedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }
}
