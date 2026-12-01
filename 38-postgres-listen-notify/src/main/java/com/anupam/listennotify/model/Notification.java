package com.anupam.listennotify.model;

import java.time.Instant;

/**
 * A row of the {@code notifications} table.
 *
 * @param id        generated primary key
 * @param userId    user the notification is for
 * @param title     short title
 * @param body      optional longer text, may be null
 * @param read      whether the user has read it
 * @param createdAt insert time
 * @author Anupam
 */
public record Notification(long id, String userId, String title, String body, boolean read, Instant createdAt) {
}
