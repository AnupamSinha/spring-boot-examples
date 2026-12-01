package com.anupam.duckdb;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HTTP API tests with MockMvc against the deterministic 10,000-row dataset. */
class AnalyticsApiTest extends AbstractDuckDbTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void shouldReturnRevenueByCountrySortedByRevenue() throws Exception {
        Map<String, Long> revenue = REF.revenueBy(Reference.Order::country);
        String top = revenue.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();

        mvc.perform(get("/api/analytics/revenue").param("groupBy", "country").param("sort", "revenue")
                        .param("direction", "desc").param("limit", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].key").value(top))
                .andExpect(jsonPath("$[0].revenueCents").value(revenue.get(top)));
    }

    @Test
    void shouldReadCsvWhenAsked() throws Exception {
        mvc.perform(get("/api/analytics/revenue").param("source", "csv").param("groupBy", "category")
                        .param("sort", "key").param("direction", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("books"))
                .andExpect(jsonPath("$[0].orders").value(ROWS / 4));
    }

    @Test
    void shouldReturnDailyRevenue() throws Exception {
        mvc.perform(get("/api/analytics/daily").param("from", "2024-01-01").param("to", "2024-01-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[0].day").value("2024-01-01"));
    }

    @Test
    void shouldReturnTopOrdersPercentilesAndPivot() throws Exception {
        mvc.perform(get("/api/analytics/top-orders").param("n", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(10));
        mvc.perform(get("/api/analytics/percentiles").param("groupBy", "category"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(4));
        mvc.perform(get("/api/analytics/pivot"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns.length()").value(4))
                .andExpect(jsonPath("$.rows.length()").value(5));
    }

    @Test
    void shouldRejectBadParametersWithProblemDetail() throws Exception {
        mvc.perform(get("/api/analytics/revenue").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").exists());
        mvc.perform(get("/api/analytics/revenue").param("limit", "abc")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/analytics/daily").param("from", "2024-03-01").param("to", "2024-02-01"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/analytics/revenue").param("groupBy", "amount_cents; DROP TABLE x"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldStreamNdjson() throws Exception {
        MvcResult started = mvc.perform(get("/api/analytics/orders/stream").param("country", "JP").param("limit", "10"))
                .andExpect(request().asyncStarted()).andReturn();
        MvcResult done = mvc.perform(asyncDispatch(started)).andExpect(status().isOk()).andReturn();

        String[] lines = done.getResponse().getContentAsString().strip().split("\n");
        assertThat(lines).hasSize(10);
        assertThat(lines[0]).contains("\"country\":\"JP\"");
    }

    @Test
    void shouldExportAndPreviewParquetOverHttp() throws Exception {
        mvc.perform(post("/api/exports").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"api-export\",\"dataset\":\"revenue-by-country\",\"overwrite\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rows").value(5))
                .andExpect(jsonPath("$.file").value("api-export.parquet"));
        mvc.perform(get("/api/exports/api-export").param("limit", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/exports")).andExpect(status().isOk());
        mvc.perform(get("/api/exports/missing-one")).andExpect(status().isNotFound());
        mvc.perform(post("/api/exports").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"api-export\",\"dataset\":\"revenue-by-country\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/exports").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"dataset\":\"select * from secrets\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldServeCacheAndOltpEndpoints() throws Exception {
        mvc.perform(get("/api/cache/status")).andExpect(status().isOk()).andExpect(jsonPath("$.rows").isNumber());
        mvc.perform(get("/api/cache/revenue-by-country")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
        mvc.perform(get("/api/oltp/revenue-by-country")).andExpect(status().isOk());
        mvc.perform(post("/api/oltp/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":1,\"country\":\"us\",\"category\":\"books\",\"amountCents\":100}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/cache/refresh")).andExpect(status().isOk());
    }

    @Test
    void shouldRegenerateTheDataset() throws Exception {
        mvc.perform(post("/api/dataset/generate").param("rows", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/dataset")).andExpect(status().isOk()).andExpect(jsonPath("$.generated").value(true));
    }
}
