package com.anupam.ollama.routing;

import com.anupam.ollama.chat.ChatService;
import com.anupam.ollama.chat.GenerationOptions;
import org.springframework.stereotype.Component;

/**
 * Backend that sends prompts to the local Ollama model.
 */
@Component
public class LocalBackend implements LlmBackend {

    private final ChatService chatService;

    /**
     * Creates the backend.
     *
     * @param chatService the local chat service
     */
    public LocalBackend(ChatService chatService) {
        this.chatService = chatService;
    }

    @Override
    public String name() {
        return "local";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public String complete(String prompt) {
        return chatService.ask(prompt, GenerationOptions.none());
    }
}
