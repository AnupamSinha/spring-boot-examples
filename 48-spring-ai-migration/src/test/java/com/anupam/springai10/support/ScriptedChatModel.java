package com.anupam.springai10.support;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.DefaultToolCallingManager;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;

/**
 * A fake {@link ChatModel} that replies from a script and records every prompt it receives.
 *
 * <p>Real provider models run the tool loop themselves: when a reply contains tool calls, they execute
 * them with a {@link ToolCallingManager} and call the model again with the tool results appended. This
 * fake repeats that loop, so tests exercise the real {@code ChatClient} tool registration and the real
 * {@code @Tool} method invocation. No network is used.
 */
public class ScriptedChatModel implements ChatModel {

    private final ToolCallingManager toolCallingManager = DefaultToolCallingManager.builder().build();
    private final Deque<Function<Prompt, AssistantMessage>> script = new ArrayDeque<>();
    private final List<Prompt> prompts = new CopyOnWriteArrayList<>();
    private volatile ChatOptions defaultOptions = defaultFakeOptions();

    private static ChatOptions defaultFakeOptions() {
        return ToolCallingChatOptions.builder().model("fake-model").temperature(0.0).build();
    }

    /** Clears the script and the recorded prompts and restores the default options. */
    public synchronized void reset() {
        script.clear();
        prompts.clear();
        defaultOptions = defaultFakeOptions();
    }

    /**
     * Queues a plain text reply.
     *
     * @param text the reply text
     * @return this model
     */
    public synchronized ScriptedChatModel reply(String text) {
        script.add(prompt -> new AssistantMessage(text));
        return this;
    }

    /**
     * Queues a reply computed from the prompt the model receives.
     *
     * @param responder computes the reply text from the prompt
     * @return this model
     */
    public synchronized ScriptedChatModel replyWith(Function<Prompt, String> responder) {
        script.add(prompt -> new AssistantMessage(responder.apply(prompt)));
        return this;
    }

    /**
     * Queues a reply that asks for one tool call.
     *
     * @param toolName the tool name
     * @param jsonArguments the tool arguments as JSON
     * @return this model
     */
    public synchronized ScriptedChatModel callTool(String toolName, String jsonArguments) {
        script.add(prompt -> new AssistantMessage("", java.util.Map.of(),
                List.of(new ToolCall("call-" + (prompts.size()), "function", toolName, jsonArguments))));
        return this;
    }

    /**
     * Queues a step that throws, to simulate a transport or authentication failure.
     *
     * @param error the exception to throw
     * @return this model
     */
    public synchronized ScriptedChatModel failWith(RuntimeException error) {
        script.add(prompt -> {
            throw error;
        });
        return this;
    }

    /**
     * Replaces the default options reported by {@link #getDefaultOptions()}.
     *
     * @param options the new default options
     */
    public void setDefaultOptions(ChatOptions options) {
        this.defaultOptions = options;
    }

    /**
     * All prompts received so far, in order, including the repeated calls of a tool loop.
     *
     * @return a snapshot of the recorded prompts
     */
    public List<Prompt> prompts() {
        return List.copyOf(prompts);
    }

    /**
     * The most recent prompt.
     *
     * @return the last prompt received
     */
    public Prompt lastPrompt() {
        return prompts.get(prompts.size() - 1);
    }

    /**
     * Text of all user messages of a prompt joined with newlines.
     *
     * @param prompt the prompt
     * @return the user text
     */
    public static String userText(Prompt prompt) {
        StringBuilder sb = new StringBuilder();
        for (Message message : prompt.getInstructions()) {
            if (message.getMessageType() == MessageType.USER) {
                sb.append(message.getText()).append('\n');
            }
        }
        return sb.toString();
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        Function<Prompt, AssistantMessage> step;
        synchronized (this) {
            step = script.poll();
        }
        if (step == null) {
            throw new IllegalStateException("ScriptedChatModel script is exhausted");
        }
        ChatResponse response = new ChatResponse(List.of(new Generation(step.apply(prompt))));
        if (ToolCallingChatOptions.isInternalToolExecutionEnabled(prompt.getOptions()) && response.hasToolCalls()) {
            ToolExecutionResult result = toolCallingManager.executeToolCalls(prompt, response);
            return call(new Prompt(result.conversationHistory(), prompt.getOptions()));
        }
        return response;
    }

    @Override
    public ChatOptions getDefaultOptions() {
        return defaultOptions.copy();
    }
}
