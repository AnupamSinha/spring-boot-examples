package com.anupam.taskqueue.handler;

import com.anupam.taskqueue.core.PermanentFailureException;
import com.anupam.taskqueue.core.TaskContext;
import com.anupam.taskqueue.core.TaskHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Demo handler for the {@code send-email} task type. It only logs; no mail is sent. A recipient of
 * {@code fail@example.com} always throws, to show retries and the dead-letter queue.
 *
 * @author Anupam
 */
@Component
public class SendEmailHandler implements TaskHandler<SendEmailHandler.EmailPayload> {

    private static final Logger log = LoggerFactory.getLogger(SendEmailHandler.class);

    /**
     * Payload of a {@code send-email} task.
     *
     * @param to      recipient address
     * @param subject subject line
     * @param body    message body
     */
    public record EmailPayload(String to, String subject, String body) {
    }

    @Override
    public String type() {
        return "send-email";
    }

    @Override
    public Class<EmailPayload> payloadType() {
        return EmailPayload.class;
    }

    @Override
    public void handle(EmailPayload payload, TaskContext context) {
        if (payload.to() == null || payload.to().isBlank()) {
            throw new PermanentFailureException("Recipient is required");
        }
        if ("fail@example.com".equals(payload.to())) {
            throw new IllegalStateException("Simulated delivery failure");
        }
        log.info("Pretending to send email to {} subject='{}' (task {}, attempt {})",
                payload.to(), payload.subject(), context.taskId(), context.attempt());
    }
}
