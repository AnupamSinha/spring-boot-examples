package com.anupam.authserver;

import static com.anupam.authserver.OAuthTestSupport.SECRET;
import static com.anupam.authserver.OAuthTestSupport.clientCredentialsToken;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ClientCredentialsFlowTest {

    @Autowired
    MockMvc mvc;

    @Test
    void issuesJwtWithCustomClaims() throws Exception {
        Map<String, Object> response = clientCredentialsToken(mvc, "reporting-job", "read");

        assertThat(response).containsEntry("token_type", "Bearer");
        assertThat(response).doesNotContainKey("refresh_token");
        JWTClaimsSet claims = OAuthTestSupport.parse((String) response.get("access_token")).getJWTClaimsSet();
        assertThat(claims.getIssuer()).isEqualTo("http://localhost:9000");
        assertThat(claims.getSubject()).isEqualTo("reporting-job");
        assertThat(claims.getStringListClaim("roles")).containsExactly("SERVICE");
        assertThat(claims.getStringListClaim("permissions")).containsExactly("payments:read");
        assertThat(claims.getStringClaim("tenant_id")).isEqualTo("acme");
        assertThat(claims.getStringClaim("source")).isEqualTo("spring-authorization-server");
        assertThat(claims.getExpirationTime().getTime() - claims.getIssueTime().getTime())
                .isEqualTo(5 * 60 * 1000L);
    }

    @Test
    void tokenVerifiesAgainstPublishedJwks() throws Exception {
        String token = (String) clientCredentialsToken(mvc, "reporting-job", "read").get("access_token");
        String jwksJson = mvc.perform(get("/oauth2/jwks")).andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].kid").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        SignedJWT jwt = SignedJWT.parse(token);
        RSAKey key = (RSAKey) JWKSet.parse(jwksJson).getKeyByKeyId(jwt.getHeader().getKeyID());

        assertThat(key).isNotNull();
        assertThat(key.isPrivate()).as("private key must never be published").isFalse();
        assertThat(jwt.verify(new RSASSAVerifier(key.toRSAPublicKey()))).isTrue();
    }

    @Test
    void tamperedTokenFailsVerification() throws Exception {
        String token = (String) clientCredentialsToken(mvc, "reporting-job", "read").get("access_token");
        String jwksJson = mvc.perform(get("/oauth2/jwks")).andReturn().getResponse().getContentAsString();
        String[] parts = token.split("\\.");
        // change the payload (claims) while keeping the original signature
        String otherPayload = clientCredentialsToken(mvc, "payment-service", "read").get("access_token")
                .toString().split("\\.")[1];
        SignedJWT tampered = SignedJWT.parse(parts[0] + "." + otherPayload + "." + parts[2]);
        RSAKey key = (RSAKey) JWKSet.parse(jwksJson).getKeyByKeyId(tampered.getHeader().getKeyID());

        assertThat(tampered.verify(new RSASSAVerifier(key.toRSAPublicKey()))).isFalse();
    }

    @Test
    void introspectionThenRevocation() throws Exception {
        String token = (String) clientCredentialsToken(mvc, "reporting-job", "read").get("access_token");

        mvc.perform(post("/oauth2/introspect").with(httpBasic("payment-service", SECRET)).param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.client_id").value("reporting-job"))
                .andExpect(jsonPath("$.scope").value("read"))
                .andExpect(jsonPath("$.iss").value("http://localhost:9000"))
                .andExpect(jsonPath("$.roles[0]").value("SERVICE"))
                .andExpect(jsonPath("$.tenant_id").value("acme"));

        mvc.perform(post("/oauth2/revoke").with(httpBasic("reporting-job", SECRET)).param("token", token)
                        .param("token_type_hint", "access_token"))
                .andExpect(status().isOk());

        mvc.perform(post("/oauth2/introspect").with(httpBasic("payment-service", SECRET)).param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void unknownClientIsRejected() throws Exception {
        mvc.perform(post("/oauth2/token").with(httpBasic("no-such-client", SECRET))
                        .param("grant_type", "client_credentials").param("scope", "read"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_client"));
    }

    @Test
    void wrongSecretIsRejected() throws Exception {
        mvc.perform(post("/oauth2/token").with(httpBasic("reporting-job", "wrong"))
                        .param("grant_type", "client_credentials").param("scope", "read"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_client"));
    }

    @Test
    void scopeNotRegisteredForClientIsRejected() throws Exception {
        mvc.perform(post("/oauth2/token").with(httpBasic("reporting-job", SECRET))
                        .param("grant_type", "client_credentials").param("scope", "admin"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_scope"));
    }

    @Test
    void publicClientCannotUseClientCredentials() throws Exception {
        mvc.perform(post("/oauth2/token").param("grant_type", "client_credentials")
                        .param("client_id", "spa-frontend").param("scope", "read")
                        .accept("application/json"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void machineClientCannotRedeemAnAuthorizationCode() throws Exception {
        mvc.perform(post("/oauth2/token").with(httpBasic("reporting-job", SECRET))
                        .param("grant_type", "authorization_code").param("code", "x")
                        .param("redirect_uri", OAuthTestSupport.REDIRECT))
                .andExpect(status().isBadRequest());
    }
}
