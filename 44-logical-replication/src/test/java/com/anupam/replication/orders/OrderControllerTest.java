package com.anupam.replication.orders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.replication.config.ApiExceptionHandler;
import com.anupam.replication.cutover.WriteExecutor;
import com.anupam.replication.cutover.WriteGate;
import com.anupam.replication.routing.Database;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class OrderControllerTest {

    private final WriteGate gate = new WriteGate(Database.SOURCE);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        OrderService service = new OrderService(new OrderServiceTest.RecordingStore(),
                new WriteExecutor(gate, Duration.ofMillis(50)));
        mvc = MockMvcBuilders.standaloneSetup(new OrderController(service))
                .setControllerAdvice(new ApiExceptionHandler()).build();
    }

    @Test
    void createAnswers201WithTheDatabaseThatTookTheWrite() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":7,\"totalCents\":500}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.database").value("SOURCE"));
    }

    @Test
    void createAnswers503WithRetryAfterWhileASwitchHoldsTheGate() throws Exception {
        gate.close();

        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":7,\"totalCents\":500}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.error").value("WRITES_PAUSED"));
    }

    @Test
    void createAnswers400ForInvalidInput() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":0,\"totalCents\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void getReturnsAnExistingOrderAndReadsStayAvailableWhileWritesArePaused() throws Exception {
        gate.close();

        mvc.perform(get("/api/orders/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("NEW"));
    }

    @Test
    void getAnswers404ForAnUnknownOrder() throws Exception {
        mvc.perform(get("/api/orders/99")).andExpect(status().isNotFound());
    }

    @Test
    void countReturnsTheNumberOfRows() throws Exception {
        mvc.perform(get("/api/orders/count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0));
    }
}
