package com.anupam.duckdb.web;

import com.anupam.duckdb.cache.AnalyticsCacheService.CacheNotLoadedException;
import com.anupam.duckdb.data.SampleDataService.DatasetMissingException;
import com.anupam.duckdb.export.ExportService.ExportExistsException;
import com.anupam.duckdb.export.ExportService.ExportNotFoundException;
import com.anupam.duckdb.query.InvalidRequestException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps application exceptions to RFC 9457 problem responses. */
@RestControllerAdvice
public class ApiExceptionHandler {

    /**
     * Rejected input (not on a whitelist, out of range, unsafe name).
     *
     * @param e the exception
     * @return HTTP 400
     */
    @ExceptionHandler(InvalidRequestException.class)
    public ProblemDetail invalid(InvalidRequestException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /**
     * Export name already taken.
     *
     * @param e the exception
     * @return HTTP 409
     */
    @ExceptionHandler(ExportExistsException.class)
    public ProblemDetail exists(ExportExistsException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    /**
     * Sample files missing.
     *
     * @param e the exception
     * @return HTTP 409
     */
    @ExceptionHandler(DatasetMissingException.class)
    public ProblemDetail datasetMissing(DatasetMissingException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    /**
     * Unknown export.
     *
     * @param e the exception
     * @return HTTP 404
     */
    @ExceptionHandler(ExportNotFoundException.class)
    public ProblemDetail notFound(ExportNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    /**
     * Cache queried before the first refresh.
     *
     * @param e the exception
     * @return HTTP 503
     */
    @ExceptionHandler(CacheNotLoadedException.class)
    public ProblemDetail cacheNotLoaded(CacheNotLoadedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }
}
