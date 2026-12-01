package com.anupam.globalratelimiter.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Loads the full context with {@code rate-limiter.store=memory} and the policies from the main
 * application.yml, so it needs neither Redis nor Docker. Checks that properties, policies and the interceptor wire up.
 *
 * @author Anupam
 */
@SpringBootTest(properties = "rate-limiter.store=memory")
@AutoConfigureMockMvc
class ApplicationContextTest {

    @Autowired
    MockMvc mvc;

    @Test
    void policiesFromPropertiesAreEnforced() throws Exception {
        // "login" policy: capacity 5, lease 2. Distinct API key keeps the test isolated.
        int ok = 0;
        for (int i = 0; i < 10; i++) {
            int code = mvc.perform(get("/api/login").header("X-API-Key", "ctx-test"))
                    .andReturn().getResponse().getStatus();
            if (code == 200) {
                ok++;
            }
        }
        org.assertj.core.api.Assertions.assertThat(ok).isBetween(1, 5);
        mvc.perform(get("/api/login").header("X-API-Key", "ctx-test"))
                .andExpect(header().exists("RateLimit-Policy"));
    }

    @Test
    void publicRouteIsNotLimited() throws Exception {
        mvc.perform(get("/api/public")).andExpect(status().isOk());
    }
}
