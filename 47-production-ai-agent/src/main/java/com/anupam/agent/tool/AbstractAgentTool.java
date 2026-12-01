package com.anupam.agent.tool;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

/**
 * Base class for tools declared with a single {@code @Tool} method. The callback is built with
 * {@link ToolCallbacks#from(Object...)}, so the JSON schema is generated from the method signature.
 */
public abstract class AbstractAgentTool implements AgentTool {

    /** Key in the {@link ToolContext} holding the authenticated user id. */
    public static final String USER_ID = "userId";

    /** Key in the {@link ToolContext} holding the conversation id. */
    public static final String CONVERSATION_ID = "conversationId";

    private volatile ToolCallback callback;

    @Override
    public ToolCallback callback() {
        ToolCallback result = callback;
        if (result == null) {
            ToolCallback[] callbacks = ToolCallbacks.from(this);
            if (callbacks.length != 1) {
                throw new IllegalStateException(getClass().getSimpleName() + " must declare exactly one @Tool method");
            }
            result = callbacks[0];
            callback = result;
        }
        return result;
    }

    @Override
    public String name() {
        return callback().getToolDefinition().name();
    }

    /** Reads the authenticated user id passed through the {@link ToolContext}. */
    protected static String userId(ToolContext context) {
        Object value = context == null ? null : context.getContext().get(USER_ID);
        if (value == null) {
            throw new ToolFailureException("No authenticated user for this call");
        }
        return value.toString();
    }

    /**
     * Requires a field holding 1 to 18 decimal digits and returns it.
     *
     * @throws ToolValidationException when the field is missing, blank or not a plain number
     */
    protected static String requireDigits(JsonNode arguments, String field) {
        if (arguments == null || !arguments.isObject() || !arguments.hasNonNull(field)
                || arguments.get(field).asText().isBlank()) {
            throw new ToolValidationException(field + " is required and must not be empty");
        }
        String value = arguments.get(field).asText().trim();
        if (!value.matches("[0-9]{1,18}")) {
            throw new ToolValidationException(field + " must be a number with 1 to 18 digits");
        }
        return value;
    }
}
