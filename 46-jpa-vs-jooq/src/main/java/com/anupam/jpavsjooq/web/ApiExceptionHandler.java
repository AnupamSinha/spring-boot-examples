package com.anupam.jpavsjooq.web;

import com.anupam.jpavsjooq.domain.OrderNotFoundException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps domain and persistence exceptions to HTTP problem responses.
 *
 * @author Anupam
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    /**
     * Missing order.
     *
     * @param e the exception
     * @return a 404 problem
     */
    @ExceptionHandler(OrderNotFoundException.class)
    public ProblemDetail notFound(OrderNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    /**
     * Stale version, raised by all four implementations.
     *
     * @param e the exception
     * @return a 409 problem
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail conflict(OptimisticLockingFailureException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The order was changed by someone else. Reload it and retry with the current version.");
    }
}
