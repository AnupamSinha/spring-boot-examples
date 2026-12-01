package com.anupam.jpavsjooq;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * HTTP-level checks. The same URL returns the same body for every implementation.
 */
class OrderControllerTest extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void findByIdWorksForEveryImplementation() throws Exception {
        for (String impl : new String[]{"jpa", "jooq", "jdbc-client", "spring-data-jdbc"}) {
            mockMvc.perform(get("/api/{impl}/orders/1", impl))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.customerEmail").value("customer08@example.com"))
                    .andExpect(jsonPath("$.totalCents").value(4875))
                    .andExpect(jsonPath("$.items.length()").value(2));
        }
    }

    @Test
    void unknownImplementationIsNotFound() throws Exception {
        mockMvc.perform(get("/api/hibernate-6/orders/1")).andExpect(status().isNotFound());
    }

    @Test
    void unknownOrderIsNotFound() throws Exception {
        mockMvc.perform(get("/api/jooq/orders/9999")).andExpect(status().isNotFound());
    }

    @Test
    void topCustomersReport() throws Exception {
        mockMvc.perform(get("/api/jooq/reports/top-customers").param("since", "2025-02-01T00:00:00Z").param("limit", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void monthlyRevenueReport() throws Exception {
        mockMvc.perform(get("/api/jpa/reports/monthly-revenue")
                        .param("from", "2025-01-01T00:00:00Z").param("to", "2025-07-01T00:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].previousMonthRevenueCents").doesNotExist())
                .andExpect(jsonPath("$[1].previousMonthRevenueCents").value(72625));
    }

    @Test
    void keysetPageEndpointReturnsACursor() throws Exception {
        mockMvc.perform(get("/api/spring-data-jdbc/orders/page").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(5))
                .andExpect(jsonPath("$.next.id").exists());
    }

    @Test
    void searchEndpointFiltersByStatus() throws Exception {
        mockMvc.perform(get("/api/jdbc-client/orders").param("status", "PENDING").param("limit", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(15))
                .andExpect(jsonPath("$[0].status").value("PENDING"));
    }

    @Test
    void staleVersionReturnsConflict() throws Exception {
        for (String impl : new String[]{"jpa", "jooq", "jdbc-client", "spring-data-jdbc"}) {
            sampleData.reload();
            String body = "{\"status\":\"SHIPPED\",\"version\":0}";
            mockMvc.perform(put("/api/{impl}/orders/1/status", impl).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.version").value(1));
            mockMvc.perform(put("/api/{impl}/orders/1/status", impl).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isConflict());
        }
    }
}
