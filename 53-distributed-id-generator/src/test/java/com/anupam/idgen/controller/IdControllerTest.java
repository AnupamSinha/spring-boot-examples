package com.anupam.idgen.controller;

import com.anupam.idgen.service.SnowflakeIdGenerator;
import com.anupam.idgen.service.UuidV7Generator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-layer tests for {@link IdController}.
 *
 * @author Anupam
 */
@WebMvcTest(IdController.class)
class IdControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SnowflakeIdGenerator snowflake;

    @MockitoBean
    private UuidV7Generator uuidV7;

    /** Verifies a Snowflake ID above 2^53 is serialized as a quoted JSON string with all digits. */
    @Test
    void shouldReturnSnowflakeAsJsonString() throws Exception {
        when(snowflake.nextId()).thenReturn(1234567890123456789L);
        mockMvc.perform(get("/api/ids/snowflake"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"id\":\"1234567890123456789\"")))
                .andExpect(jsonPath("$.id").value("1234567890123456789"));
    }

    /** Verifies the UUID v7 endpoint returns the canonical text form. */
    @Test
    void shouldReturnUuidV7() throws Exception {
        UUID uuid = UUID.fromString("018f4a7e-1c3b-7abc-8def-0123456789ab");
        when(uuidV7.next()).thenReturn(uuid);
        mockMvc.perform(get("/api/ids/uuidv7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(uuid.toString()));
    }

    /** Verifies decoding the worked example from the blog post. */
    @Test
    void shouldDecodeSnowflake() throws Exception {
        mockMvc.perform(get("/api/ids/snowflake/4194304000028677/decode"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("4194304000028677"))
                .andExpect(jsonPath("$.timestamp").value("2020-01-12T13:46:40Z"))
                .andExpect(jsonPath("$.machineId").value(7))
                .andExpect(jsonPath("$.sequence").value(5));
    }

    /** Verifies non-numeric, negative and overflowing IDs yield 400. */
    @Test
    void shouldRejectInvalidIds() throws Exception {
        mockMvc.perform(get("/api/ids/snowflake/abc/decode")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/ids/snowflake/-5/decode")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/ids/snowflake/99999999999999999999/decode")).andExpect(status().isBadRequest());
    }
}
