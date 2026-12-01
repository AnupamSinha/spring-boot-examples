package com.anupam.springai10.controller;

import java.util.UUID;
import java.util.regex.Pattern;

import com.anupam.springai10.dto.AnswerReply;
import com.anupam.springai10.dto.ChatReply;
import com.anupam.springai10.dto.ChatRequest;
import com.anupam.springai10.dto.ModelInfo;
import com.anupam.springai10.dto.TextRequest;
import com.anupam.springai10.dto.TicketSummary;
import com.anupam.springai10.service.PolicyIngestionService;
import com.anupam.springai10.service.SupportBot;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * REST API of the support bot.
 *
 * <p>The endpoints have no authentication. In a real service the conversation ID would be derived from
 * the authenticated user and not accepted from the client, because a guessed ID would load another
 * user's history into the prompt.
 */
@RestController
@RequestMapping("/api/support")
public class SupportController {

    private static final Pattern CONVERSATION_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final int MAX_TEXT_LENGTH = 4000;

    private final SupportBot supportBot;
    private final PolicyIngestionService ingestionService;
    private final ChatModel chatModel;

    /**
     * Creates the controller.
     *
     * @param supportBot the bot
     * @param ingestionService the policy ingestion service
     * @param chatModel the active chat model, used to report its default options
     */
    public SupportController(SupportBot supportBot, PolicyIngestionService ingestionService, ChatModel chatModel) {
        this.supportBot = supportBot;
        this.ingestionService = ingestionService;
        this.chatModel = chatModel;
    }

    /**
     * Sends a customer message. A new conversation ID is created if the request has none.
     *
     * @param request the message and optional conversation ID
     * @return the answer and the conversation ID to reuse
     */
    @PostMapping("/chat")
    public ChatReply chat(@RequestBody ChatRequest request) {
        String message = requireText(request.message(), "message");
        String conversationId = request.conversationId();
        if (conversationId == null || conversationId.isBlank()) {
            conversationId = UUID.randomUUID().toString();
        }
        else if (!CONVERSATION_ID.matcher(conversationId).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "conversationId must match [A-Za-z0-9_-]{1,64}");
        }
        return new ChatReply(conversationId, supportBot.ask(conversationId, message));
    }

    /**
     * Turns a customer message into a structured ticket summary.
     *
     * @param request the customer message
     * @return the parsed summary
     */
    @PostMapping("/summarize")
    public TicketSummary summarize(@RequestBody TextRequest request) {
        String text = requireText(request.text(), "text");
        return supportBot.summarize(text).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.BAD_GATEWAY, "The model reply could not be parsed"));
    }

    /**
     * Answers a policy question from the ingested policy documents.
     *
     * @param request the question
     * @return the answer
     */
    @PostMapping("/policy")
    public AnswerReply policy(@RequestBody TextRequest request) {
        return new AnswerReply(supportBot.answerPolicyQuestion(requireText(request.text(), "text")));
    }

    /**
     * Reloads the policy documents into the vector store.
     *
     * @return the number of chunks written
     */
    @PostMapping("/policy/reload")
    public java.util.Map<String, Integer> reload() {
        return java.util.Map.of("chunks", ingestionService.ingest());
    }

    /**
     * Reports the default chat options of the active model.
     *
     * @return the default model name and temperature
     */
    @GetMapping("/model")
    public ModelInfo model() {
        ChatOptions options = chatModel.getDefaultOptions();
        return new ModelInfo(options.getModel(), options.getTemperature());
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " must not be blank");
        }
        if (value.length() > MAX_TEXT_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    field + " must be at most " + MAX_TEXT_LENGTH + " characters");
        }
        return value;
    }
}
