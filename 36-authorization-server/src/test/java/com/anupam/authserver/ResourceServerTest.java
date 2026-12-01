package com.anupam.authserver;

import static com.anupam.authserver.OAuthTestSupport.SECRET;
import static com.anupam.authserver.OAuthTestSupport.clientCredentialsToken;
import static com.anupam.authserver.OAuthTestSupport.pkceTokens;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** Tokens minted by the real endpoints are presented to the companion resource server. */
@SpringBootTest
@AutoConfigureMockMvc
class ResourceServerTest {

    @Autowired
    MockMvc mvc;

    private static String bearer(Object token) {
        return "Bearer " + token;
    }

    @Test
    void publicEndpointNeedsNoToken() throws Exception {
        mvc.perform(get("/api/public/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void missingOrGarbageTokenIsUnauthorized() throws Exception {
        mvc.perform(get("/api/payments")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/payments").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminRoleClaimGrantsAdminEndpoint() throws Exception {
        Object token = pkceTokens(mvc, "alice", "read").get("access_token");

        mvc.perform(get("/api/admin/users").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/whoami").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sub").value("alice"))
                .andExpect(jsonPath("$.roles[?(@ == 'ADMIN')]").exists())
                .andExpect(jsonPath("$.tenant_id").value("acme"));
    }

    @Test
    void plainUserIsForbiddenFromAdminEndpointButCanReadPayments() throws Exception {
        Object token = pkceTokens(mvc, "bob", "read").get("access_token");

        mvc.perform(get("/api/admin/users").header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/payments").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
    }

    @Test
    void machineTokenUsesPermissionsClaim() throws Exception {
        Object token = clientCredentialsToken(mvc, "reporting-job", "read").get("access_token");

        mvc.perform(get("/api/payments").header("Authorization", bearer(token))).andExpect(status().isOk());
        mvc.perform(get("/api/admin/users").header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/whoami").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.roles[0]").value("SERVICE"))
                .andExpect(jsonPath("$.tenant_id").value("acme"));
    }

    @Test
    void revokedJwtIsStillAcceptedByStatelessResourceServer() throws Exception {
        Object token = clientCredentialsToken(mvc, "reporting-job", "read").get("access_token");
        mvc.perform(post("/oauth2/revoke").with(httpBasic("reporting-job", SECRET)).param("token", (String) token))
                .andExpect(status().isOk());

        // The resource server validates the signature and expiry locally and never asks the
        // authorization server, so revocation alone does not stop a JWT. Short lifetimes or a
        // revocation check (see README) are required.
        mvc.perform(get("/api/payments").header("Authorization", bearer(token))).andExpect(status().isOk());
    }
}
