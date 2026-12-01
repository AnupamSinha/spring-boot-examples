package com.anupam.agent.web;

import com.anupam.agent.approval.ApprovalException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps approval failures to HTTP statuses. */
@RestControllerAdvice
public class AgentExceptionHandler {

    /** 404 when the action does not exist for the user, 409 when it was already resolved or expired. */
    @ExceptionHandler(ApprovalException.class)
    public ResponseEntity<Map<String, String>> approval(ApprovalException e) {
        HttpStatus status = e.reason() == ApprovalException.Reason.NOT_FOUND
                ? HttpStatus.NOT_FOUND : HttpStatus.CONFLICT;
        return ResponseEntity.status(status).body(Map.of("error", e.getMessage()));
    }
}
