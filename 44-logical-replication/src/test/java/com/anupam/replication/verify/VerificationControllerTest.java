package com.anupam.replication.verify;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.replication.config.ApiExceptionHandler;
import com.anupam.replication.testing.FakeDigestReader;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class VerificationControllerTest {

    private MockMvc mvcFor(FakeDigestReader source, FakeDigestReader target) {
        VerificationService service = new VerificationService(source, target, List.of(TableSpec.parse("orders")));
        return MockMvcBuilders.standaloneSetup(new VerificationController(service))
                .setControllerAdvice(new ApiExceptionHandler()).build();
    }

    @Test
    void reportsAConsistentPair() throws Exception {
        FakeDigestReader both = new FakeDigestReader().with("public.orders", 3000, "123456");

        mvcFor(both, both).perform(get("/api/verification"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(true))
                .andExpect(jsonPath("$.summary").value("ok"))
                .andExpect(jsonPath("$.tables[0].result").value("MATCH"))
                .andExpect(jsonPath("$.tables[0].source.rowCount").value(3000));
    }

    @Test
    void reportsADivergence() throws Exception {
        FakeDigestReader source = new FakeDigestReader().with("public.orders", 3000, "1");
        FakeDigestReader target = new FakeDigestReader().with("public.orders", 2999, "1");

        mvcFor(source, target).perform(get("/api/verification"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(false))
                .andExpect(jsonPath("$.tables[0].result").value("ROW_COUNT_MISMATCH"));
    }
}
