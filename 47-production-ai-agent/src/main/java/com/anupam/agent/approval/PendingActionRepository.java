package com.anupam.agent.approval;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Stores pending approvals and resolves each one at most once. */
@Repository
public class PendingActionRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    /** Creates the repository. */
    public PendingActionRepository(JdbcTemplate jdbc, ObjectMapper objectMapper, Clock clock) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Saves a new pending action and returns it. */
    public PendingAction create(String conversationId, String userId, String toolCallId, String toolName,
                                String arguments, List<StoredMessage> turn, Duration ttl) {
        String id = UUID.randomUUID().toString();
        Instant now = Instant.now(clock);
        Instant expires = now.plus(ttl);
        try {
            jdbc.update("""
                            INSERT INTO agent_pending_action
                                (id, conversation_id, user_id, tool_call_id, tool_name, arguments, turn_json,
                                 status, created_at, expires_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)
                            """,
                    id, conversationId, userId, toolCallId, toolName, arguments,
                    objectMapper.writeValueAsString(turn), Timestamp.from(now), Timestamp.from(expires));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize the paused turn", e);
        }
        return new PendingAction(id, conversationId, userId, toolCallId, toolName, arguments, turn, expires);
    }

    /** Finds a pending action that belongs to the user. Other users get an empty result. */
    public Optional<PendingAction> findForUser(String id, String userId) {
        return jdbc.query("""
                        SELECT id, conversation_id, user_id, tool_call_id, tool_name, arguments, turn_json, expires_at
                        FROM agent_pending_action WHERE id = ? AND user_id = ?
                        """,
                (rs, i) -> new PendingAction(rs.getString("id"), rs.getString("conversation_id"),
                        rs.getString("user_id"), rs.getString("tool_call_id"), rs.getString("tool_name"),
                        rs.getString("arguments"), readTurn(rs.getString("turn_json")),
                        rs.getTimestamp("expires_at").toInstant()),
                id, userId).stream().findFirst();
    }

    /**
     * Atomically moves a PENDING, unexpired action to APPROVED or DECLINED.
     *
     * @return true when this caller won the transition, false when it was already resolved or expired
     */
    public boolean resolve(String id, boolean approved) {
        return jdbc.update("UPDATE agent_pending_action SET status = ? "
                        + "WHERE id = ? AND status = 'PENDING' AND expires_at > ?",
                approved ? "APPROVED" : "DECLINED", id, Timestamp.from(Instant.now(clock))) == 1;
    }

    private List<StoredMessage> readTurn(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored turn is corrupt", e);
        }
    }
}
