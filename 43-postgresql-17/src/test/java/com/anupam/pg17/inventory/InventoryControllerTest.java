package com.anupam.pg17.inventory;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.pg17.web.ApiExceptionHandler;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class InventoryControllerTest {

    private final ShipmentService service = mock(ShipmentService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new InventoryController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void shipmentReturnsRowsAndCounts() throws Exception {
        when(service.apply(any())).thenReturn(new ShipmentResult(
                List.of(new MergeRow("UPDATE", "SKU-100", "Widget A", 70),
                        new MergeRow("INSERT", "SKU-200", "Widget B", 30)),
                Map.of("INSERT", 1L, "UPDATE", 1L)));

        mvc.perform(post("/api/inventory/shipments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\":[{\"sku\":\"SKU-100\",\"name\":\"Widget A\",\"quantity\":50}],"
                                + "\"pruneEmpty\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(2))
                .andExpect(jsonPath("$.rows[0].action").value("UPDATE"))
                .andExpect(jsonPath("$.rows[0].quantity").value(70))
                .andExpect(jsonPath("$.countByAction.INSERT").value(1));
    }

    @Test
    void validationFailureBecomes400WithMessage() throws Exception {
        when(service.apply(any())).thenThrow(new IllegalArgumentException("lines must not be empty"));

        mvc.perform(post("/api/inventory/shipments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("lines must not be empty"));
    }

    @Test
    void malformedJsonBecomes400() throws Exception {
        mvc.perform(post("/api/inventory/shipments").contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listReturnsInventory() throws Exception {
        when(service.list()).thenReturn(List.of(
                new InventoryItem("SKU-100", "Widget A", 70, Instant.parse("2025-01-01T00:00:00Z"))));

        mvc.perform(get("/api/inventory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sku").value("SKU-100"))
                .andExpect(jsonPath("$[0].quantity").value(70));
    }
}
