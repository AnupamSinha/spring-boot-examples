package com.anupam.idgen.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full-context test with the real generators and {@code idgen.machine-id=9}. Needs no external services.
 *
 * @author Anupam
 */
@SpringBootTest(properties = "idgen.machine-id=9")
@AutoConfigureMockMvc
class IdApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    /** Verifies a generated Snowflake ID is a numeric string that decodes to the configured machine ID. */
    @Test
    void shouldGenerateSnowflakeWithConfiguredMachineId() throws Exception {
        String body = mockMvc.perform(get("/api/ids/snowflake"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(matchesPattern("\\d{1,19}")))
                .andReturn().getResponse().getContentAsString();
        JsonNode json = objectMapper.readTree(body);
        String id = json.get("id").asText();

        mockMvc.perform(get("/api/ids/snowflake/" + id + "/decode"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.machineId").value(9));
    }

    /** Verifies the UUID v7 endpoint returns a version 7, RFC 9562 variant UUID. */
    @Test
    void shouldGenerateUuidV7() throws Exception {
        mockMvc.perform(get("/api/ids/uuidv7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(
                        matchesPattern("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")));
    }
}
