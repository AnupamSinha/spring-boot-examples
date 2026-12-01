package com.anupam.agent.audit;

import com.anupam.agent.guardrails.GuardrailService;
import com.anupam.agent.tool.ToolOutcome;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Writes one row per tool call. Arguments and the result summary are redacted and truncated before
 * they are stored, because tool results can contain personal data.
 */
@Repository
public class ToolAuditRepository {

    private static final int MAX_ARGS = 4000;
    private static final int MAX_RESULT = 500;

    /**
     * One audit row.
     *
     * @param requestId      request that made the call
     * @param conversationId conversation of the call
     * @param userId         authenticated user
     * @param toolName       tool name as sent by the model
     * @param arguments      redacted arguments
     * @param resultSummary  redacted, truncated result or error
     * @param outcome        how the call ended
     * @param durationMs     execution time
     */
    public record AuditEntry(String requestId, String conversationId, String userId, String toolName,
                             String arguments, String resultSummary, String outcome, long durationMs) {
    }

    private final JdbcTemplate jdbc;
    private final GuardrailService guardrails;
    private final Clock clock;

    /** Creates the repository. */
    public ToolAuditRepository(JdbcTemplate jdbc, GuardrailService guardrails, Clock clock) {
        this.jdbc = jdbc;
        this.guardrails = guardrails;
        this.clock = clock;
    }

    /** Records one tool call. */
    public void record(String requestId, String conversationId, String userId, String toolName,
                       String arguments, String result, ToolOutcome outcome, long durationMs) {
        jdbc.update("""
                        INSERT INTO agent_tool_audit
                            (request_id, conversation_id, user_id, tool_name, arguments, result_summary,
                             outcome, success, duration_ms, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                requestId, conversationId, userId, truncate(toolName, 100),
                truncate(guardrails.redact(arguments).text(), MAX_ARGS),
                truncate(guardrails.redact(result).text(), MAX_RESULT),
                outcome.name(), outcome == ToolOutcome.SUCCESS, (int) Math.min(durationMs, Integer.MAX_VALUE),
                Timestamp.from(Instant.now(clock)));
    }

    /** Returns the audit rows of a conversation, oldest first. */
    public List<AuditEntry> findByConversation(String conversationId) {
        return jdbc.query("""
                        SELECT request_id, conversation_id, user_id, tool_name, arguments, result_summary,
                               outcome, duration_ms
                        FROM agent_tool_audit WHERE conversation_id = ? ORDER BY id
                        """,
                (rs, i) -> new AuditEntry(rs.getString("request_id"), rs.getString("conversation_id"),
                        rs.getString("user_id"), rs.getString("tool_name"), rs.getString("arguments"),
                        rs.getString("result_summary"), rs.getString("outcome"), rs.getLong("duration_ms")),
                conversationId);
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
