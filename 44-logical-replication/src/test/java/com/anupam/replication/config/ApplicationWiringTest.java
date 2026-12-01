package com.anupam.replication.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Starts the whole application context without any database: the pools connect lazily, and the endpoints
 * used here do not touch a database. Checks that the beans wire and that the actuator endpoint is exposed.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApplicationWiringTest {

    @Autowired
    MockMvc mvc;

    @Test
    void cutoverEndpointReportsTheInitialState() throws Exception {
        mvc.perform(get("/actuator/cutover"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value("SOURCE"))
                .andExpect(jsonPath("$.phase").value("STEADY"))
                .andExpect(jsonPath("$.writeGateOpen").value(true));
    }

    @Test
    void cutoverEndpointRejectsAnUnknownTarget() throws Exception {
        mvc.perform(post("/actuator/cutover").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"target\":\"nowhere\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.outcome").value("INVALID"));
    }
}
