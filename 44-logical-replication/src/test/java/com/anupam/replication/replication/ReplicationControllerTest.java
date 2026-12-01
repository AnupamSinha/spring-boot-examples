package com.anupam.replication.replication;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.replication.config.ApiExceptionHandler;
import com.anupam.replication.config.ReplicationProperties;
import com.anupam.replication.routing.Database;
import com.anupam.replication.testing.FakeProbe;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ReplicationControllerTest {

    private final FakeProbe probe = new FakeProbe(Lsn.parse("0/2000"));
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        ReplicationProperties.Connection connection = new ReplicationProperties.Connection("jdbc:x", "u", "p", 1);
        ReplicationProperties properties = new ReplicationProperties(Database.SOURCE, connection, connection,
                "fwd_slot", "rev_slot", Duration.ofSeconds(1), Duration.ofSeconds(1), Duration.ofMillis(1), true,
                Duration.ofSeconds(1), 1000, List.of("public"), List.of("public.orders"), 1024, 1_000_000, 5_000_000);
        LagService service = new LagService(probe, new LagInterpreter(new LagThresholds(1024, 1_000_000, 5_000_000)));
        mvc = MockMvcBuilders.standaloneSetup(new ReplicationController(service, properties))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void reportsTheForwardSlotOnTheSourceByDefault() throws Exception {
        probe.queue("fwd_slot", Optional.of(FakeProbe.active("fwd_slot", "0/2000", "0/2000")));

        mvc.perform(get("/api/replication/lag"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publisher").value("SOURCE"))
                .andExpect(jsonPath("$.slotName").value("fwd_slot"))
                .andExpect(jsonPath("$.assessment.state").value("HEALTHY"))
                .andExpect(jsonPath("$.sample.currentLsn").value("0/2000"))
                .andExpect(jsonPath("$.sample.confirmedFlushLsn").value("0/2000"));
    }

    @Test
    void reportsTheReverseSlotWhenAskedForTheTarget() throws Exception {
        probe.queue("rev_slot", Optional.of(FakeProbe.active("rev_slot", "0/2000", "0/10")));

        mvc.perform(get("/api/replication/lag").param("publisher", "target"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publisher").value("TARGET"))
                .andExpect(jsonPath("$.slotName").value("rev_slot"));
    }

    @Test
    void aMissingSlotIsAReportNotAnError() throws Exception {
        probe.queue("other", Optional.empty());

        mvc.perform(get("/api/replication/lag").param("slot", "other"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assessment.state").value("SLOT_MISSING"))
                .andExpect(jsonPath("$.assessment.severity").value("CRITICAL"))
                .andExpect(jsonPath("$.sample").doesNotExist());
    }

    @Test
    void unknownPublisherIsABadRequest() throws Exception {
        mvc.perform(get("/api/replication/lag").param("publisher", "nowhere"))
                .andExpect(status().isBadRequest());
    }
}
