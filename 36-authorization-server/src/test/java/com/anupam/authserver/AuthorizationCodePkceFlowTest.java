package com.anupam.authserver;

import static com.anupam.authserver.OAuthTestSupport.authorize;
import static com.anupam.authserver.OAuthTestSupport.challenge;
import static com.anupam.authserver.OAuthTestSupport.exchangeCode;
import static com.anupam.authserver.OAuthTestSupport.json;
import static com.anupam.authserver.OAuthTestSupport.login;
import static com.anupam.authserver.OAuthTestSupport.newVerifier;
import static com.anupam.authserver.OAuthTestSupport.pkceTokens;
import static com.anupam.authserver.OAuthTestSupport.queryParam;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import com.nimbusds.jwt.JWTClaimsSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class AuthorizationCodePkceFlowTest {

    @Autowired
    MockMvc mvc;

    @Test
    void unauthenticatedAuthorizeRequestRedirectsBrowserToLogin() throws Exception {
        MvcResult result = mvc.perform(get(OAuthTestSupport.authorizeUri("spa-frontend",
                        OAuthTestSupport.REDIRECT, "read", challenge(newVerifier()))).accept("text/html"))
                .andExpect(status().is3xxRedirection()).andReturn();

        assertThat(result.getResponse().getHeader("Location")).endsWith("/login");
    }

    @Test
    void fullFlowIssuesTokensWithUserClaims() throws Exception {
        String verifier = newVerifier();
        MockHttpSession session = login(mvc, "alice");
        String redirect = authorize(mvc, session, "openid read write", challenge(verifier));

        assertThat(redirect).startsWith(OAuthTestSupport.REDIRECT + "?");
        assertThat(queryParam(redirect, "state")).isEqualTo("xyz");
        MvcResult tokenResult = exchangeCode(mvc, queryParam(redirect, "code"), verifier);
        assertThat(tokenResult.getResponse().getStatus()).isEqualTo(200);
        Map<String, Object> tokens = json(tokenResult);

        assertThat(tokens).containsKeys("access_token", "id_token");
        assertThat(tokens).as("public clients get no refresh token").doesNotContainKey("refresh_token");
        JWTClaimsSet claims = OAuthTestSupport.parse((String) tokens.get("access_token")).getJWTClaimsSet();
        assertThat(claims.getSubject()).isEqualTo("alice");
        assertThat(claims.getStringListClaim("roles")).containsExactlyInAnyOrder("ADMIN", "USER");
        assertThat(claims.getStringListClaim("permissions"))
                .containsExactlyInAnyOrder("payments:read", "payments:write", "users:manage");
        assertThat(claims.getStringClaim("tenant_id")).isEqualTo("acme");
        assertThat(claims.getStringListClaim("scope")).containsExactlyInAnyOrder("openid", "read", "write");

        JWTClaimsSet idToken = OAuthTestSupport.parse((String) tokens.get("id_token")).getJWTClaimsSet();
        assertThat(idToken.getSubject()).isEqualTo("alice");
        assertThat(idToken.getStringClaim("email")).isEqualTo("alice@example.com");
        assertThat(idToken.getStringClaim("name")).isEqualTo("Alice");
    }

    @Test
    void wrongCodeVerifierIsRejected() throws Exception {
        MockHttpSession session = login(mvc, "alice");
        String redirect = authorize(mvc, session, "read", challenge(newVerifier()));

        MvcResult result = exchangeCode(mvc, queryParam(redirect, "code"), newVerifier());

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(result)).containsEntry("error", "invalid_grant");
    }

    @Test
    void authorizationCodeCanBeUsedOnlyOnce() throws Exception {
        String verifier = newVerifier();
        MockHttpSession session = login(mvc, "alice");
        String code = queryParam(authorize(mvc, session, "read", challenge(verifier)), "code");

        assertThat(exchangeCode(mvc, code, verifier).getResponse().getStatus()).isEqualTo(200);
        MvcResult second = exchangeCode(mvc, code, verifier);

        assertThat(second.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(second)).containsEntry("error", "invalid_grant");
    }

    @Test
    void publicClientWithoutCodeChallengeIsRejected() throws Exception {
        MockHttpSession session = login(mvc, "alice");

        String redirect = authorize(mvc, session, "read", null);

        assertThat(queryParam(redirect, "error")).isEqualTo("invalid_request");
        assertThat(queryParam(redirect, "code")).isNull();
    }

    @Test
    void unregisteredRedirectUriIsNotFollowed() throws Exception {
        MockHttpSession session = login(mvc, "alice");

        mvc.perform(get(OAuthTestSupport.authorizeUri("spa-frontend", "http://evil.example/callback", "read",
                        challenge(newVerifier()))).session(session))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void userInfoReturnsProfileClaims() throws Exception {
        Map<String, Object> tokens = pkceTokens(mvc, "bob", "openid profile email");

        mvc.perform(get("/userinfo").header("Authorization", "Bearer " + tokens.get("access_token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sub").value("bob"))
                .andExpect(jsonPath("$.email").value("bob@example.com"))
                .andExpect(jsonPath("$.name").value("Bob"));
    }

    @Test
    void userInfoRequiresAccessToken() throws Exception {
        mvc.perform(get("/userinfo").accept("application/json")).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshTokenIsRotatedAndOldOneIsRejected() throws Exception {
        String redirectUri = "http://localhost:8080/login/oauth2/code/payment-service";
        String verifier = newVerifier();
        String redirect = authorize(mvc, login(mvc, "alice"), "payment-service", redirectUri, "read",
                challenge(verifier));
        MvcResult codeResult = mvc.perform(post("/oauth2/token").with(httpBasic("payment-service", "secret"))
                .param("grant_type", "authorization_code").param("code", queryParam(redirect, "code"))
                .param("redirect_uri", redirectUri).param("code_verifier", verifier)).andReturn();
        assertThat(codeResult.getResponse().getStatus()).isEqualTo(200);
        String oldRefresh = (String) json(codeResult).get("refresh_token");
        assertThat(oldRefresh).isNotBlank();

        MvcResult refreshed = mvc.perform(post("/oauth2/token").with(httpBasic("payment-service", "secret"))
                .param("grant_type", "refresh_token").param("refresh_token", oldRefresh)).andReturn();
        assertThat(refreshed.getResponse().getStatus()).isEqualTo(200);
        Map<String, Object> newTokens = json(refreshed);
        assertThat(newTokens.get("refresh_token")).isNotEqualTo(oldRefresh);
        JWTClaimsSet claims = OAuthTestSupport.parse((String) newTokens.get("access_token")).getJWTClaimsSet();
        assertThat(claims.getStringListClaim("roles")).containsExactlyInAnyOrder("ADMIN", "USER");

        mvc.perform(post("/oauth2/token").with(httpBasic("payment-service", "secret"))
                        .param("grant_type", "refresh_token").param("refresh_token", oldRefresh))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));
    }
}
