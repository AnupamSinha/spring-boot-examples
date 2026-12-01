package com.anupam.listennotify.web;

import com.anupam.listennotify.model.Notification;
import com.anupam.listennotify.store.NotificationStore;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * REST and SSE endpoints. Creating a notification only inserts a row; the database trigger and the
 * listener deliver it to SSE subscribers.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationStore store;
    private final SseHub hub;

    /**
     * Creates the controller.
     *
     * @param store notification store
     * @param hub   SSE hub
     */
    public NotificationController(NotificationStore store, SseHub hub) {
        this.store = store;
        this.hub = hub;
    }

    /**
     * Inserts a notification.
     *
     * @param request notification fields
     * @return 201 with the stored row, or 400 if validation fails
     */
    @PostMapping
    public ResponseEntity<Notification> create(@RequestBody NotificationRequest request) {
        String error = request.validate();
        if (error != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, error);
        }
        Notification saved = store.insert(request.userId(), request.title(), request.body());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    /**
     * Opens an SSE stream of new notifications for a user. Events are named {@code notification}
     * and carry the row as JSON, with the row id as the SSE event id.
     *
     * @param userId user to stream for
     * @return the SSE emitter
     */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam String userId) {
        if (userId.isBlank() || userId.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid userId");
        }
        return hub.subscribe(userId);
    }

    /**
     * Lists unread notifications for a user, newest first.
     *
     * @param userId user id
     * @return unread rows
     */
    @GetMapping("/unread/{userId}")
    public List<Notification> unread(@PathVariable String userId) {
        return store.findUnread(userId);
    }
}
