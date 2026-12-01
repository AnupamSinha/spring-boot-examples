package com.anupam.taskqueue.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Whole app with the in-memory broker and workers running: a task that always fails goes through
 * its retries (short backoff) into the dead-letter queue, and a good task completes.
 */
@SpringBootTest(properties = {
        "task-queue.broker=memory",
        "task-queue.promote-interval=20ms",
        "task-queue.poll-interval=10ms",
        "task-queue.retry.base-delay=20ms",
        "task-queue.retry.max-delay=100ms"})
@AutoConfigureMockMvc
class EndToEndMemoryTest {

    @Autowired
    MockMvc mvc;

    @Test
    void failingTaskEndsInTheDeadLetterQueueAndGoodTaskCompletes() throws Exception {
        mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"send-email\",\"maxAttempts\":3,"
                                + "\"payload\":{\"to\":\"fail@example.com\",\"subject\":\"s\",\"body\":\"b\"}}"))
                .andExpect(status().isAccepted());
        mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"generate-report\","
                                + "\"payload\":{\"reportType\":\"monthly\",\"format\":\"PDF\"}}"))
                .andExpect(status().isAccepted());

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                mvc.perform(get("/api/tasks/stats"))
                        .andExpect(jsonPath("$.deadLetter").value(1))
                        .andExpect(jsonPath("$.ready.total").value(0))
                        .andExpect(jsonPath("$.processing").value(0))
                        .andExpect(jsonPath("$.delayed").value(0)));

        mvc.perform(get("/api/tasks/dead-letter"))
                .andExpect(jsonPath("$[0].task.type").value("send-email"))
                .andExpect(jsonPath("$[0].attempts").value(3));
    }
}
