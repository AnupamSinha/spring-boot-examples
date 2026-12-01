package com.anupam.agent.web;

import com.anupam.agent.core.AgentOrchestrator;
import com.anupam.agent.core.AgentRequest;
import com.anupam.agent.core.AgentResponse;
import com.anupam.agent.memory.ConversationRepository;
import jakarta.annotation.PreDestroy;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * REST API for the agent.
 *
 * <p>The user comes from the {@code X-User-Id} header. That is a stand-in for real authentication:
 * in production take the user from the security context and never from a client-controlled header.
 */
@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private static final Logger log = LoggerFactory.getLogger(AgentController.class);
    private static final Pattern USER_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final Pattern WORD = Pattern.compile("\\S+\\s*");
    private static final long SSE_TIMEOUT_MS = 120_000L;

    private final AgentOrchestrator orchestrator;
    private final ConversationRepository conversations;
    private final ExecutorService streamExecutor = Executors.newVirtualThreadPerTaskExecutor();

    /** Creates the controller. */
    public AgentController(AgentOrchestrator orchestrator, ConversationRepository conversations) {
        this.orchestrator = orchestrator;
        this.conversations = conversations;
    }

    /** Sends one message to the agent and maps the outcome to an HTTP status. */
    @PostMapping("/chat")
    public ResponseEntity<AgentResponse> chat(@RequestHeader("X-User-Id") String userId,
                                              @Valid @RequestBody ChatRequest request) {
        String user = requireUser(userId);
        String conversationId = resolveConversation(user, request.conversationId());
        return toHttp(orchestrator.execute(new AgentRequest(user, conversationId, request.message())));
    }

    /** Approves or declines a pending state-changing action and resumes the agent. */
    @PostMapping("/approvals/{actionId}")
    public ResponseEntity<AgentResponse> decide(@RequestHeader("X-User-Id") String userId,
                                                @PathVariable String actionId,
                                                @Valid @RequestBody ApprovalDecision decision) {
        return toHttp(orchestrator.resolveApproval(requireUser(userId), actionId, decision.approved()));
    }

    /**
     * Like {@link #chat} but delivers the answer as server-sent events. The tool loop runs without
     * streaming, then the final, already guardrail-checked answer is sent word by word as
     * {@code token} events, followed by one {@code done} event holding the full response. This does
     * not stream tokens from the model.
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestHeader("X-User-Id") String userId,
                             @Valid @RequestBody ChatRequest request) {
        String user = requireUser(userId);
        String conversationId = resolveConversation(user, request.conversationId());
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        AtomicBoolean closed = new AtomicBoolean();
        emitter.onCompletion(() -> closed.set(true));
        emitter.onTimeout(() -> closed.set(true));
        emitter.onError(e -> closed.set(true));

        streamExecutor.submit(() -> {
            try {
                AgentResponse response = orchestrator.execute(
                        new AgentRequest(user, conversationId, request.message()));
                if (response.status() == com.anupam.agent.core.AgentStatus.SUCCESS) {
                    Matcher words = WORD.matcher(response.message());
                    while (words.find() && !closed.get()) {
                        emitter.send(SseEmitter.event().name("token").data(words.group()));
                    }
                }
                if (!closed.get()) {
                    emitter.send(SseEmitter.event().name("done").data(response, MediaType.APPLICATION_JSON));
                    emitter.complete();
                }
            } catch (IOException e) {
                log.debug("Client went away during stream: {}", e.toString());
                emitter.complete();
            } catch (RuntimeException e) {
                log.error("Streaming request failed", e);
                try {
                    emitter.send(SseEmitter.event().name("error").data("The request failed"));
                } catch (IOException ignored) {
                    // client already gone
                }
                emitter.complete();
            }
        });
        return emitter;
    }

    /** Stops the stream executor on shutdown. */
    @PreDestroy
    void shutdown() {
        streamExecutor.shutdownNow();
    }

    private String requireUser(String userId) {
        if (userId == null || !USER_ID.matcher(userId).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid X-User-Id");
        }
        return userId;
    }

    /** Creates a conversation, or checks ownership of the one the client named. Foreign ids look like missing ones. */
    private String resolveConversation(String userId, String requested) {
        if (requested == null || requested.isBlank()) {
            return conversations.create(userId);
        }
        if (!conversations.isOwnedBy(requested, userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found");
        }
        return requested;
    }

    private ResponseEntity<AgentResponse> toHttp(AgentResponse response) {
        return switch (response.status()) {
            case SUCCESS -> ResponseEntity.ok(response);
            case BLOCKED -> ResponseEntity.unprocessableEntity().body(response);
            case APPROVAL_REQUIRED -> ResponseEntity.accepted().body(response);
            case COST_LIMITED -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(response);
            case MAX_ITERATIONS -> ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).body(response);
            case LOOP_DETECTED -> ResponseEntity.status(HttpStatus.LOOP_DETECTED).body(response);
            case UNAVAILABLE -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .header("Retry-After", "30").body(response);
        };
    }
}
