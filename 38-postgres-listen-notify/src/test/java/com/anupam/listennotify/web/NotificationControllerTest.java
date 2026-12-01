package com.anupam.listennotify.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.listennotify.support.InMemoryNotificationStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class NotificationControllerTest {

    private final InMemoryNotificationStore store = new InMemoryNotificationStore();
    private final SseHub hub = new SseHub();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new NotificationController(store, hub)).build();
    }

    @Test
    void createInsertsAndReturns201() throws Exception {
        mvc.perform(post("/api/notifications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"user-42\",\"title\":\"Hi\",\"body\":\"there\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.userId").value("user-42"))
                .andExpect(jsonPath("$.title").value("Hi"));
        assertThat(store.maxId()).isEqualTo(1);
    }

    @Test
    void createRejectsMissingFields() throws Exception {
        mvc.perform(post("/api/notifications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"no user\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/notifications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"u\",\"title\":\"  \"}"))
                .andExpect(status().isBadRequest());
        assertThat(store.maxId()).isZero();
    }

    @Test
    void createRejectsOverlongTitle() throws Exception {
        String title = "x".repeat(256);
        mvc.perform(post("/api/notifications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"u\",\"title\":\"" + title + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unreadListsRowsForUser() throws Exception {
        store.insert("alice", "one", null);
        store.insert("bob", "two", null);
        mvc.perform(get("/api/notifications/unread/alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("one"));
    }

    @Test
    void streamOpensAnSseSubscription() throws Exception {
        mvc.perform(get("/api/notifications/stream").param("userId", "alice")
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted());
        assertThat(hub.subscriberCount("alice")).isEqualTo(1);
    }

    @Test
    void streamRejectsBlankUser() throws Exception {
        mvc.perform(get("/api/notifications/stream").param("userId", " ")
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isBadRequest());
    }
}
