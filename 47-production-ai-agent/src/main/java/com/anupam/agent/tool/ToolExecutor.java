package com.anupam.agent.tool;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.stereotype.Component;

/**
 * Runs a tool under a timeout on a virtual thread. Cancelling only interrupts the thread, so a
 * tool blocked in code that ignores interrupts keeps running; set timeouts on the HTTP clients and
 * database statements the tool uses as well.
 */
@Component
public class ToolExecutor {

    /** Raised when a tool exceeds its timeout. */
    public static class ToolTimeoutException extends RuntimeException {
        /** Creates the exception. */
        public ToolTimeoutException(String message) {
            super(message);
        }
    }

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * Executes the tool's callback.
     *
     * @return the callback's result string
     * @throws ToolTimeoutException when the timeout elapses
     * @throws ToolFailureException when the tool throws
     */
    public String run(AgentTool tool, String arguments, ToolContext context, Duration timeout) {
        Future<String> future = executor.submit(() -> tool.callback().call(arguments, context));
        try {
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new ToolTimeoutException("Tool " + tool.name() + " timed out after " + timeout.toMillis() + " ms");
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new ToolFailureException("Tool call was interrupted");
        } catch (ExecutionException e) {
            throw new ToolFailureException(messageOf(e.getCause()), e.getCause());
        }
    }

    /** Spring AI wraps tool exceptions in ToolExecutionException; show the model the original message. */
    private static String messageOf(Throwable error) {
        Throwable root = error;
        if (root instanceof ToolExecutionException && root.getCause() != null) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message == null || message.isBlank() ? root.getClass().getSimpleName() : message;
    }

    /** Stops the executor on shutdown. */
    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
