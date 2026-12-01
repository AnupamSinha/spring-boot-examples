package com.anupam.ollama.routing;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hybrid routing endpoint.
 */
@RestController
@RequestMapping("/api/route")
public class RouterController {

    private final HybridRouter router;

    /**
     * Creates the controller.
     *
     * @param router the router
     */
    public RouterController(HybridRouter router) {
        this.router = router;
    }

    /**
     * Request body for routed chat.
     *
     * @param message   the user message
     * @param sensitive true if the message must stay on the local machine. Defaults to false when omitted
     */
    public record RouteRequest(@NotBlank @Size(max = 8000) String message, boolean sensitive) {
    }

    /**
     * Answers a message through the hybrid router.
     *
     * @param request the message
     * @return the answer and the routing details
     */
    @PostMapping
    public RoutedResponse route(@Valid @RequestBody RouteRequest request) {
        return router.respond(request.message(), request.sensitive());
    }
}
