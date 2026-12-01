package com.anupam.taskqueue.web;

import com.anupam.taskqueue.core.InvalidTaskException;
import com.anupam.taskqueue.core.UnknownTaskTypeException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns submission errors into 400 responses.
 *
 * @author Anupam
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    /**
     * Unknown task type.
     *
     * @param e the exception
     * @return problem detail with status 400
     */
    @ExceptionHandler(UnknownTaskTypeException.class)
    public ProblemDetail unknownType(UnknownTaskTypeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /**
     * Invalid payload or option.
     *
     * @param e the exception
     * @return problem detail with status 400
     */
    @ExceptionHandler(InvalidTaskException.class)
    public ProblemDetail invalid(InvalidTaskException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }
}
