package com.anupam.pg17.events;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.pg17.web.ApiExceptionHandler;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class EventControllerTest {

    private final EventService service = mock(EventService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new EventController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void createPassesRawBodyAndReturns201WithId() throws Exception {
        String body = "{\"event\":\"order_placed\"}";
        when(service.record(body)).thenReturn(7L);

        mvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(7));

        verify(service).record(body);
    }

    @Test
    void createMapsValidationErrorTo400() throws Exception {
        when(service.record("[]")).thenThrow(new IllegalArgumentException("event body must be a JSON object"));

        mvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("event body must be a JSON object"));
    }

    @Test
    void itemsAreSerializedWithNumbers() throws Exception {
        when(service.items()).thenReturn(List.of(
                new OrderItemRow(1, 1, "A100", 2, new BigDecimal("49.99"), new BigDecimal("99.98"))));

        mvc.perform(get("/api/events/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].eventId").value(1))
                .andExpect(jsonPath("$[0].sku").value("A100"))
                .andExpect(jsonPath("$[0].lineTotal").value(99.98));
    }

    @Test
    void summaryKeepsNullsForMissingFields() throws Exception {
        when(service.summaries()).thenReturn(List.of(
                new EventSummary(3, "order_placed", null, null, null, null, null, "NONE")));

        mvc.perform(get("/api/events/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].coupon").value("NONE"))
                .andExpect(jsonPath("$[0].customerId").doesNotExist());
    }
}
