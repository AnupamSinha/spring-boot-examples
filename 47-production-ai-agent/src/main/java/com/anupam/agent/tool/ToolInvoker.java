package com.anupam.agent.tool;

import com.anupam.agent.audit.ToolAuditRepository;
import com.anupam.agent.config.AgentProperties;
import com.anupam.agent.metrics.AgentMetrics;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.stereotype.Component;

/**
 * Runs one model-requested tool call end to end: look up the tool, parse and validate the
 * arguments, execute under a timeout, then write the audit row and the metric. It never throws:
 * every failure becomes a {@link ToolResult} the model can read and react to.
 */
@Component
public class ToolInvoker {

    private static final Logger log = LoggerFactory.getLogger(ToolInvoker.class);
    private static final int MAX_NAME_LENGTH = 64;

    private final ToolRegistry registry;
    private final ToolExecutor executor;
    private final ToolAuditRepository audit;
    private final AgentMetrics metrics;
    private final ObjectMapper objectMapper;
    private final AgentProperties properties;

    /** Creates the invoker. */
    public ToolInvoker(ToolRegistry registry, ToolExecutor executor, ToolAuditRepository audit,
                       AgentMetrics metrics, ObjectMapper objectMapper, AgentProperties properties) {
        this.registry = registry;
        this.executor = executor;
        this.audit = audit;
        this.metrics = metrics;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    /** Executes a tool call and returns its result. */
    public ToolResult invoke(ToolCallContext ctx, ToolCall call) {
        long start = System.nanoTime();
        Optional<AgentTool> found = registry.find(call.name());
        if (found.isEmpty()) {
            return finish(ctx, call, ToolOutcome.UNKNOWN_TOOL,
                    "Unknown tool: " + sanitize(call.name()) + ". Available tools: " + registry.names(), start);
        }
        AgentTool tool = found.get();

        JsonNode arguments;
        try {
            arguments = parse(call.arguments());
            tool.validateArguments(arguments);
        } catch (ToolValidationException e) {
            return finish(ctx, call, ToolOutcome.VALIDATION_REJECTED, "Invalid arguments: " + e.getMessage(), start);
        }

        try {
            ToolContext toolContext = new ToolContext(Map.of(
                    AbstractAgentTool.USER_ID, ctx.userId(),
                    AbstractAgentTool.CONVERSATION_ID, ctx.conversationId()));
            String output = executor.run(tool, arguments.toString(), toolContext, properties.toolTimeout());
            return finish(ctx, call, ToolOutcome.SUCCESS, output, start);
        } catch (ToolExecutor.ToolTimeoutException e) {
            return finish(ctx, call, ToolOutcome.TIMEOUT, e.getMessage(), start);
        } catch (ToolFailureException e) {
            return finish(ctx, call, ToolOutcome.FAILURE, "Tool failed: " + e.getMessage(), start);
        } catch (RuntimeException e) {
            log.error("Unexpected error in tool {}", sanitize(call.name()), e);
            return finish(ctx, call, ToolOutcome.FAILURE, "Tool failed with an unexpected error", start);
        }
    }

    /** True when the call names a registered tool that requires approval and its arguments are valid. */
    public boolean needsApproval(ToolCall call) {
        Optional<AgentTool> tool = registry.find(call.name());
        if (tool.isEmpty() || !tool.get().requiresApproval()) {
            return false;
        }
        try {
            tool.get().validateArguments(parse(call.arguments()));
            return true;
        } catch (ToolValidationException e) {
            return false;
        }
    }

    /**
     * Records a call that was deliberately not executed (loop blocked, approval pending, declined) in
     * the audit log and metrics, and returns the result to show the model.
     */
    public ToolResult recordSynthetic(ToolCallContext ctx, ToolCall call, ToolOutcome outcome, String message) {
        return finish(ctx, call, outcome, message, System.nanoTime());
    }

    private JsonNode parse(String arguments) {
        try {
            JsonNode node = objectMapper.readTree(arguments == null || arguments.isBlank() ? "{}" : arguments);
            if (node == null || !node.isObject()) {
                throw new ToolValidationException("arguments must be a JSON object");
            }
            return node;
        } catch (JsonProcessingException e) {
            throw new ToolValidationException("arguments are not valid JSON");
        }
    }

    private ToolResult finish(ToolCallContext ctx, ToolCall call, ToolOutcome outcome, String output, long startNanos) {
        long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
        String toolTag = registry.find(call.name()).isPresent() ? call.name() : "unknown";
        metrics.recordToolCall(toolTag, outcome.name().toLowerCase(), durationMs);
        try {
            audit.record(ctx.requestId(), ctx.conversationId(), ctx.userId(), sanitize(call.name()),
                    call.arguments(), output, outcome, durationMs);
        } catch (RuntimeException e) {
            // An audit failure must not hide the tool result, but it must be loud.
            log.error("Failed to write audit row for tool {}", sanitize(call.name()), e);
        }
        return new ToolResult(call.id(), sanitize(call.name()), outcome, output, durationMs);
    }

    /** Makes a model-supplied name safe to log and echo: bounded length, no control characters. */
    static String sanitize(String value) {
        if (value == null) {
            return "null";
        }
        String cleaned = value.replaceAll("\\p{Cntrl}", "?");
        return cleaned.length() <= MAX_NAME_LENGTH ? cleaned : cleaned.substring(0, MAX_NAME_LENGTH);
    }
}
