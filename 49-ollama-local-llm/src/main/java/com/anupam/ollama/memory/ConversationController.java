package com.anupam.ollama.memory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;

/**
 * Conversation endpoints.
 */
@RestController
@RequestMapping("/api/conversations/{id}")
public class ConversationController {

    private static final String ID_PATTERN = "[A-Za-z0-9_-]{1,64}";

    private final ConversationService service;

    /**
     * Creates the controller.
     *
     * @param service the conversation service
     */
    public ConversationController(ConversationService service) {
        this.service = service;
    }

    /**
     * Request body for a new message.
     *
     * @param message the user message
     */
    public record MessageRequest(@NotBlank @Size(max = 8000) String message) {
    }

    /**
     * Response body for a reply.
     *
     * @param reply the model reply
     */
    public record ReplyResponse(String reply) {
    }

    /**
     * Sends a message in a conversation.
     *
     * @param id      the conversation id, letters, digits, underscore and hyphen, up to 64 characters
     * @param request the message
     * @return the model reply
     */
    @PostMapping("/messages")
    public ReplyResponse send(@PathVariable @Pattern(regexp = ID_PATTERN) String id,
                              @Valid @RequestBody MessageRequest request) {
        return new ReplyResponse(service.reply(id, request.message()));
    }

    /**
     * Returns the stored history.
     *
     * @param id the conversation id
     * @return stored messages, oldest first
     */
    @GetMapping
    public List<ConversationService.StoredMessage> history(
            @PathVariable @Pattern(regexp = ID_PATTERN) String id) {
        return service.history(id);
    }

    /**
     * Deletes a conversation.
     *
     * @param id the conversation id
     */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@PathVariable @Pattern(regexp = ID_PATTERN) String id) {
        service.clear(id);
    }
}
