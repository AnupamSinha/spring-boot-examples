package com.anupam.taskqueue.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full Spring context with the in-memory broker and workers switched off, so queue state stays put
 * between requests. No Redis is contacted.
 */
@SpringBootTest(properties = {"task-queue.broker=memory", "task-queue.workers-enabled=false"})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class TaskApiTest {

    @Autowired
    MockMvc mvc;

    private static final String EMAIL = """
            {"type":"send-email","payload":{"to":"a@b.c","subject":"hi","body":"yo"}%s}""";

    @Test
    void enqueuedTasksShowUpInStatsByPriorityAndDelay() throws Exception {
        mvc.perform(get("/api/tasks/stats")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ready.total").value(0));

        mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                        .content(EMAIL.formatted(",\"priority\":\"HIGH\"")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.taskId", notNullValue()))
                .andExpect(jsonPath("$.duplicate").value(false));
        mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                        .content(EMAIL.formatted(",\"delaySeconds\":3600")))
                .andExpect(status().isAccepted());

        mvc.perform(get("/api/tasks/stats")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ready.high").value(1))
                .andExpect(jsonPath("$.ready.total").value(1))
                .andExpect(jsonPath("$.processing").value(0))
                .andExpect(jsonPath("$.delayed").value(1))
                .andExpect(jsonPath("$.deadLetter").value(0));
    }

    @Test
    void unknownTaskTypeIsRejectedWith400() throws Exception {
        mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"java.lang.Runtime.exec\",\"payload\":{}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown task type: java.lang.Runtime.exec"));
    }

    @Test
    void payloadThatDoesNotMatchTheHandlerIsRejectedWith400() throws Exception {
        mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"send-email\",\"payload\":{\"to\":\"a@b.c\",\"@class\":\"x.Y\"}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void idempotencyKeyHeaderDropsTheSecondSubmission() throws Exception {
        String body = EMAIL.formatted("");
        String first = mvc.perform(post("/api/tasks").header("Idempotency-Key", "welcome-17")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();

        mvc.perform(post("/api/tasks").header("Idempotency-Key", "welcome-17")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(true))
                .andExpect(jsonPath("$.taskId").value(
                        com.jayway.jsonpath.JsonPath.<String>read(first, "$.taskId")));
    }

    @Test
    void listsRegisteredTypesAndAnEmptyDeadLetterQueue() throws Exception {
        mvc.perform(get("/api/tasks/types")).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasItems("send-email", "generate-report")));
        mvc.perform(get("/api/tasks/dead-letter")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post("/api/tasks/dead-letter/nope/requeue")).andExpect(status().isNotFound());
    }
}
