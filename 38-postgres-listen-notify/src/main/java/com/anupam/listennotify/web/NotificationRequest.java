package com.anupam.listennotify.web;

/**
 * Request body for creating a notification.
 *
 * @param userId target user, required, at most 100 characters
 * @param title  title, required, at most 255 characters
 * @param body   optional text
 * @author Anupam
 */
public record NotificationRequest(String userId, String title, String body) {

    /**
     * Checks the fields against the column definitions.
     *
     * @return null if valid, otherwise a message describing the problem
     */
    public String validate() {
        if (userId == null || userId.isBlank() || userId.length() > 100) {
            return "userId is required and must be at most 100 characters";
        }
        if (title == null || title.isBlank() || title.length() > 255) {
            return "title is required and must be at most 255 characters";
        }
        return null;
    }
}
