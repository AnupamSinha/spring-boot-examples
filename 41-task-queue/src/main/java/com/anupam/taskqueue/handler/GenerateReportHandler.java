package com.anupam.taskqueue.handler;

import com.anupam.taskqueue.core.TaskContext;
import com.anupam.taskqueue.core.TaskHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Demo handler for the {@code generate-report} task type. It only logs; no report is produced.
 *
 * @author Anupam
 */
@Component
public class GenerateReportHandler implements TaskHandler<GenerateReportHandler.ReportPayload> {

    private static final Logger log = LoggerFactory.getLogger(GenerateReportHandler.class);

    /**
     * Payload of a {@code generate-report} task.
     *
     * @param reportType name of the report
     * @param format     output format, for example PDF
     */
    public record ReportPayload(String reportType, String format) {
    }

    @Override
    public String type() {
        return "generate-report";
    }

    @Override
    public Class<ReportPayload> payloadType() {
        return ReportPayload.class;
    }

    @Override
    public void handle(ReportPayload payload, TaskContext context) {
        log.info("Pretending to generate {} report as {} (task {}, attempt {})",
                payload.reportType(), payload.format(), context.taskId(), context.attempt());
    }
}
