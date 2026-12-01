package com.anupam.pg17.info;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.pg17.web.ApiExceptionHandler;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PgInfoControllerTest {

    private static final String V1 = "C232AB00-9414-11EC-B3C8-9F6BDECED846";

    private final PgInfoRepository repository = mock(PgInfoRepository.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new PgInfoController(repository))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void uuidReturnsVersionAndTimestamp() throws Exception {
        when(repository.inspectUuid(V1)).thenReturn(new UuidInfo(V1, 1, Instant.parse("2022-02-22T19:22:22Z")));

        mvc.perform(get("/api/pg/uuid").param("value", V1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void uuidWithoutTimestampKeepsNull() throws Exception {
        String v4 = "123e4567-e89b-42d3-a456-426614174000";
        when(repository.inspectUuid(v4)).thenReturn(new UuidInfo(v4, 4, null));

        mvc.perform(get("/api/pg/uuid").param("value", v4))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(4))
                .andExpect(jsonPath("$.timestamp").doesNotExist());
    }

    @Test
    void malformedUuidIsRejectedBeforeTheDatabase() throws Exception {
        for (String bad : new String[] {"not-a-uuid", "1-1-1-1-1", V1 + "0", "'; DROP TABLE x;--"}) {
            mvc.perform(get("/api/pg/uuid").param("value", bad))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(repository);
    }

    @Test
    void missingUuidParameterIs400() throws Exception {
        mvc.perform(get("/api/pg/uuid")).andExpect(status().isBadRequest());
    }

    @Test
    void checkpointerIsSerialized() throws Exception {
        when(repository.checkpointer()).thenReturn(new CheckpointerStats(5, 2, 100, 1.5, 0.5));

        mvc.perform(get("/api/pg/checkpointer"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.numTimed").value(5))
                .andExpect(jsonPath("$.numRequested").value(2))
                .andExpect(jsonPath("$.buffersWritten").value(100));
    }

    @Test
    void waitEventsPassesOptionalName() throws Exception {
        when(repository.waitEvents("ClientRead")).thenReturn(List.of(new WaitEvent("IO", "ClientRead", "desc")));

        mvc.perform(get("/api/pg/wait-events").param("name", "ClientRead"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("ClientRead"));
        mvc.perform(get("/api/pg/wait-events")).andExpect(status().isOk());

        verify(repository).waitEvents("ClientRead");
        verify(repository).waitEvents(null);
    }
}
