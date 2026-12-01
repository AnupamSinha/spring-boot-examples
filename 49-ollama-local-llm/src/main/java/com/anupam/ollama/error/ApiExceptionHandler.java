package com.anupam.ollama.error;

import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps body validation failures to 400 and model failures to 503. Other validation failures (path and query
 * parameters) use Spring's default 400 handling.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    /**
     * Handles request body validation failures.
     *
     * @param ex the validation exception
     * @return a 400 problem detail listing the invalid fields
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleInvalid(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map((FieldError e) -> e.getField() + " " + e.getDefaultMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    }

    /**
     * Handles an unavailable model.
     *
     * @param ex the exception
     * @return a 503 problem detail
     */
    @ExceptionHandler(LlmUnavailableException.class)
    public ProblemDetail handleUnavailable(LlmUnavailableException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }
}
