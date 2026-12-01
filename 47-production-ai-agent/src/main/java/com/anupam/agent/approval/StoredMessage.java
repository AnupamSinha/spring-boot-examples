package com.anupam.agent.approval;

import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;

/**
 * JSON-friendly snapshot of one in-flight message. A pending action stores the messages of the
 * paused turn so the loop can resume with the tool results the model has already seen.
 *
 * @param type          USER, ASSISTANT or TOOL
 * @param text          message text
 * @param toolCalls     tool calls of an assistant message
 * @param toolResponses tool responses of a tool message
 */
public record StoredMessage(String type, String text, List<Call> toolCalls, List<Response> toolResponses) {

    /**
     * A tool call requested by the model.
     *
     * @param id        provider call id
     * @param name      tool name
     * @param arguments raw JSON arguments
     */
    public record Call(String id, String name, String arguments) {
    }

    /**
     * A tool response returned to the model.
     *
     * @param id   provider call id
     * @param name tool name
     * @param data response text
     */
    public record Response(String id, String name, String data) {
    }

    /** Snapshots a Spring AI message. System messages are never part of a turn. */
    public static StoredMessage from(Message message) {
        if (message instanceof UserMessage user) {
            return new StoredMessage("USER", user.getText(), List.of(), List.of());
        }
        if (message instanceof AssistantMessage assistant) {
            return new StoredMessage("ASSISTANT", assistant.getText(),
                    assistant.getToolCalls().stream()
                            .map(c -> new Call(c.id(), c.name(), c.arguments())).toList(),
                    List.of());
        }
        if (message instanceof ToolResponseMessage tool) {
            return new StoredMessage("TOOL", null, List.of(),
                    tool.getResponses().stream()
                            .map(r -> new Response(r.id(), r.name(), r.responseData())).toList());
        }
        throw new IllegalArgumentException("Unsupported message type: " + message.getMessageType());
    }

    /** Rebuilds the Spring AI message. */
    public Message toMessage() {
        return switch (type) {
            case "USER" -> new UserMessage(text);
            case "ASSISTANT" -> new AssistantMessage(text == null ? "" : text, Map.of(),
                    toolCalls.stream()
                            .map(c -> new AssistantMessage.ToolCall(c.id(), "function", c.name(), c.arguments()))
                            .toList());
            case "TOOL" -> new ToolResponseMessage(
                    toolResponses.stream()
                            .map(r -> new ToolResponseMessage.ToolResponse(r.id(), r.name(), r.data())).toList());
            default -> throw new IllegalStateException("Unknown stored message type: " + type);
        };
    }
}
