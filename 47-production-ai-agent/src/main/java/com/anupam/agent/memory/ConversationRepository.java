package com.anupam.agent.memory;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Tracks who owns each conversation. A conversation id from a client is never trusted: it is
 * looked up and the owner compared with the authenticated user before any history is loaded.
 */
@Repository
public class ConversationRepository {

    private static final Pattern ID_FORMAT = Pattern.compile("[0-9a-fA-F-]{36}");

    private final JdbcTemplate jdbc;
    private final Clock clock;

    /** Creates the repository. */
    public ConversationRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Creates a conversation with a server-generated id and returns the id. */
    public String create(String userId) {
        String id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO agent_conversation (id, user_id, created_at) VALUES (?, ?, ?)",
                id, userId, Timestamp.from(Instant.now(clock)));
        return id;
    }

    /** True when the conversation exists and belongs to the user. */
    public boolean isOwnedBy(String conversationId, String userId) {
        if (conversationId == null || !ID_FORMAT.matcher(conversationId).matches()) {
            return false;
        }
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM agent_conversation WHERE id = ? AND user_id = ?",
                Integer.class, conversationId, userId);
        return count != null && count == 1;
    }
}
