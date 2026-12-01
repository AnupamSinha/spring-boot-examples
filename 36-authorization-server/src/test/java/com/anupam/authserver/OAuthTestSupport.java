package com.anupam.authserver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

/** Helpers that drive the real OAuth2 endpoints through MockMvc. */
final class OAuthTestSupport {

    static final String SECRET = "secret";
    static final String REDIRECT = "http://localhost:3000/callback";
    private static final ObjectMapper JSON = new ObjectMapper();

    private OAuthTestSupport() {
    }

    static Map<String, Object> json(MvcResult result) throws Exception {
        return JSON.readValue(result.getResponse().getContentAsString(), new TypeReference<>() {
        });
    }

    static Map<String, Object> clientCredentialsToken(MockMvc mvc, String clientId, String scope) throws Exception {
        MvcResult result = mvc.perform(post("/oauth2/token").with(httpBasic(clientId, SECRET))
                        .param("grant_type", "client_credentials").param("scope", scope))
                .andExpect(status().isOk()).andReturn();
        return json(result);
    }

    static SignedJWT parse(String jwt) throws Exception {
        return SignedJWT.parse(jwt);
    }

    static String newVerifier() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String challenge(String verifier) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }

    /** Submits the real form login and returns the authenticated session. */
    static MockHttpSession login(MockMvc mvc, String username) throws Exception {
        MvcResult result = mvc.perform(formLogin().user(username).password("password")).andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).as("login must create a session").isNotNull();
        return session;
    }

    /** Calls /oauth2/authorize as a logged-in user and returns the redirect URI the browser would follow. */
    static String authorize(MockMvc mvc, MockHttpSession session, String scope, String codeChallenge)
            throws Exception {
        return authorize(mvc, session, "spa-frontend", REDIRECT, scope, codeChallenge);
    }

    static String authorize(MockMvc mvc, MockHttpSession session, String clientId, String redirectUri,
                            String scope, String codeChallenge) throws Exception {
        MockHttpServletRequestBuilder request = get(authorizeUri(clientId, redirectUri, scope, codeChallenge))
                .session(session);
        MvcResult result = mvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()
                + " " + result.getResponse().getErrorMessage()).isEqualTo(302);
        return result.getResponse().getHeader("Location");
    }

    /**
     * Builds the authorize URL. The server reads GET parameters from the query string,
     * so MockMvc's {@code .param()} is not enough.
     */
    static java.net.URI authorizeUri(String clientId, String redirectUri, String scope, String codeChallenge) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath("/oauth2/authorize")
                .queryParam("response_type", "code").queryParam("client_id", clientId)
                .queryParam("redirect_uri", redirectUri).queryParam("scope", scope).queryParam("state", "xyz");
        if (codeChallenge != null) {
            builder.queryParam("code_challenge", codeChallenge).queryParam("code_challenge_method", "S256");
        }
        return builder.build().encode().toUri();
    }

    static String queryParam(String redirect, String name) {
        return UriComponentsBuilder.fromUriString(redirect).build().getQueryParams().getFirst(name);
    }

    static MvcResult exchangeCode(MockMvc mvc, String code, String verifier) throws Exception {
        return mvc.perform(post("/oauth2/token")
                .param("grant_type", "authorization_code").param("client_id", "spa-frontend")
                .param("code", code).param("redirect_uri", REDIRECT).param("code_verifier", verifier)).andReturn();
    }

    /** Runs login, authorize and code exchange for the public client and returns the token response. */
    static Map<String, Object> pkceTokens(MockMvc mvc, String username, String scope) throws Exception {
        String verifier = newVerifier();
        MockHttpSession session = login(mvc, username);
        String redirect = authorize(mvc, session, scope, challenge(verifier));
        MvcResult result = exchangeCode(mvc, queryParam(redirect, "code"), verifier);
        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(200);
        return json(result);
    }
}
