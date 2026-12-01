package com.anupam.listennotify.web;

import com.anupam.listennotify.model.Notification;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Keeps the open SSE connections per user and sends notifications to them. An emitter whose send
 * fails is removed, and emitters are also removed when the client disconnects or times out.
 * Sends happen on the caller's (listener) thread, so a client with a stalled connection can delay
 * delivery to others until its write fails.
 *
 * @author Anupam
 */
@Component
public class SseHub {

    private static final Logger log = LoggerFactory.getLogger(SseHub.class);

    private final ConcurrentHashMap<String, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();

    /**
     * Opens a new subscription that never times out on the server side.
     *
     * @param userId user to receive notifications for
     * @return the emitter to return from a controller method
     */
    public SseEmitter subscribe(String userId) {
        SseEmitter emitter = new SseEmitter(0L);
        register(userId, emitter);
        try {
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException | IllegalStateException e) {
            remove(userId, emitter);
        }
        return emitter;
    }

    /**
     * Registers an existing emitter and attaches cleanup callbacks.
     *
     * @param userId  user the emitter belongs to
     * @param emitter emitter to track
     */
    public void register(String userId, SseEmitter emitter) {
        emitters.computeIfAbsent(userId, k -> new CopyOnWriteArraySet<>()).add(emitter);
        emitter.onCompletion(() -> remove(userId, emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(t -> remove(userId, emitter));
    }

    /**
     * Sends a notification to every emitter of its user. Failed emitters are removed.
     *
     * @param notification the row to send
     */
    public void broadcast(Notification notification) {
        Set<SseEmitter> targets = emitters.get(notification.userId());
        if (targets == null) {
            return;
        }
        for (SseEmitter emitter : targets) {
            try {
                emitter.send(SseEmitter.event()
                        .id(String.valueOf(notification.id()))
                        .name("notification")
                        .data(notification, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                log.debug("Removing dead emitter for user {}: {}", notification.userId(), e.toString());
                remove(notification.userId(), emitter);
            }
        }
    }

    /**
     * Returns the number of tracked emitters for a user.
     *
     * @param userId user id
     * @return emitter count
     */
    public int subscriberCount(String userId) {
        Set<SseEmitter> set = emitters.get(userId);
        return set == null ? 0 : set.size();
    }

    /**
     * Completes and forgets every emitter. Called on shutdown.
     */
    @PreDestroy
    public void closeAll() {
        for (Set<SseEmitter> set : emitters.values()) {
            for (SseEmitter emitter : set) {
                try {
                    emitter.complete();
                } catch (RuntimeException e) {
                    log.debug("Ignoring error completing emitter", e);
                }
            }
        }
        emitters.clear();
    }

    private void remove(String userId, SseEmitter emitter) {
        emitters.computeIfPresent(userId, (k, set) -> {
            set.remove(emitter);
            return set.isEmpty() ? null : set;
        });
    }
}
