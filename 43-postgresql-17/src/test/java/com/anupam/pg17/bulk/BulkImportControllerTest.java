package com.anupam.pg17.bulk;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.pg17.web.ApiExceptionHandler;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class BulkImportControllerTest {

    private static final String CSV = "order_id,customer_id,total,status\n1,10,1.00,NEW\n";

    private final BulkImportService service = mock(BulkImportService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new BulkImportController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void returnsLoadedRowCountAndNotices() throws Exception {
        when(service.importOrders(CSV)).thenReturn(new ImportResult(2, List.of("1 row was skipped")));

        mvc.perform(post("/api/imports/orders").contentType("text/csv").content(CSV))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rowsLoaded").value(2))
                .andExpect(jsonPath("$.notices[0]").value("1 row was skipped"));
    }

    @Test
    void validationErrorBecomes400() throws Exception {
        when(service.importOrders(CSV)).thenThrow(new IllegalArgumentException("header must be x"));

        mvc.perform(post("/api/imports/orders").contentType("text/csv").content(CSV))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("header must be x"));
    }

    @Test
    void databaseRejectionBecomes422() throws Exception {
        when(service.importOrders(CSV)).thenThrow(new BulkLoadException("duplicate key value", new RuntimeException()));

        mvc.perform(post("/api/imports/orders").contentType("text/csv").content(CSV))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("duplicate key value"));
    }

    @Test
    void jsonContentTypeIsNotAccepted() throws Exception {
        mvc.perform(post("/api/imports/orders").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType());
    }
}
