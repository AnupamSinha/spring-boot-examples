package com.anupam.clickhouse.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.clickhouse.ingest.BatchingEventWriter;
import com.anupam.clickhouse.ingest.BufferFullException;
import com.anupam.clickhouse.ingest.WriterClosedException;
import com.anupam.clickhouse.ingest.WriterStats;
import com.anupam.clickhouse.web.ApiExceptionHandler;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** MockMvc tests of the ingestion API with a mocked writer. */
@WebMvcTest(EventController.class)
@Import({ApiExceptionHandler.class, EventControllerTest.FixedClock.class})
class EventControllerTest {

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2024-05-10T12:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired MockMvc mvc;
    @MockitoBean BatchingEventWriter writer;

    private static final String VALID = """
            {"eventType":"purchase","userId":42,"country":"DE","device":"ios","amount":12.50,"durationMs":300}
            """;

    @Test
    void acceptsAValidEventAndFillsDefaults() throws Exception {
        mvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.eventId").isNotEmpty());

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(writer).offer(captor.capture());
        Event e = captor.getValue();
        assertThat(e.eventTime()).isEqualTo(Instant.parse("2024-05-10T12:00:00Z"));
        assertThat(e.sessionId()).isEmpty();
        assertThat(e.amount()).isEqualByComparingTo(new BigDecimal("12.50"));
        assertThat(e.userId()).isEqualTo(42);
    }

    @Test
    void rejectsInvalidEventsWithoutTouchingTheWriter() throws Exception {
        String[] bad = {
                "{\"eventType\":\"\",\"userId\":1,\"country\":\"DE\",\"device\":\"ios\"}",
                "{\"eventType\":\"a b\",\"userId\":1,\"country\":\"DE\",\"device\":\"ios\"}",
                "{\"eventType\":\"purchase\",\"userId\":-1,\"country\":\"DE\",\"device\":\"ios\"}",
                "{\"eventType\":\"purchase\",\"userId\":1,\"country\":\"Germany\",\"device\":\"ios\"}",
                "{\"eventType\":\"purchase\",\"userId\":1,\"country\":\"DE\",\"device\":\"ios\",\"amount\":-1}",
                "{\"eventType\":\"purchase\",\"userId\":1,\"country\":\"DE\",\"device\":\"ios\",\"amount\":1.234}",
                "{\"eventType\":\"purchase\",\"userId\":1,\"country\":\"DE\",\"device\":\"ios\",\"durationMs\":-5}",
                "not json",
        };
        for (String body : bad) {
            mvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verify(writer, never()).offer(any());
    }

    @Test
    void answers503WithRetryAfterWhenTheBufferIsFull() throws Exception {
        doThrow(new BufferFullException("Event buffer is full (50000)")).when(writer).offer(any());

        mvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.detail").value("Event buffer is full (50000)"));
    }

    @Test
    void answers503WhenTheWriterIsClosed() throws Exception {
        doThrow(new WriterClosedException("Event writer is closed")).when(writer).offer(any());

        mvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void exposesWriterStats() throws Exception {
        when(writer.stats()).thenReturn(new WriterStats(3, 100, 2, 1, 0));

        mvc.perform(get("/api/events/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buffered").value(3))
                .andExpect(jsonPath("$.written").value(100))
                .andExpect(jsonPath("$.rejected").value(2));
    }
}
