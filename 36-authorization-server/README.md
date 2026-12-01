# Authorization Server — Spring Boot
An OAuth2 / OpenID Connect authorization server built with Spring Authorization Server, plus a small JWT-protected API in the same application.
## Features
- Spring Authorization Server 1.5.0 (managed by the Spring Boot 3.5.0 BOM) with three demo clients, seeded at startup and stored in H2 through `JdbcRegisteredClientRepository`:
  - `payment-service`: confidential client (`client_secret_basic`), grants `authorization_code`, `refresh_token`, `client_credentials`
  - `spa-frontend`: public client, `authorization_code` only, PKCE required (`ClientSettings.requireProofKey(true)`)
  - `reporting-job`: machine-to-machine client, `client_credentials` only
- Codes, tokens and consents are persisted with `JdbcOAuth2AuthorizationService` and `JdbcOAuth2AuthorizationConsentService`; the tables come from `schema.sql`
- Two security filter chains for the authorization server (protocol endpoints, and form login), plus a third chain for the `/api/**` resource server
- JWT access tokens signed with RS256; `OAuth2TokenCustomizer` adds `roles`, `permissions`, `tenant_id` and `source` claims, and `email` / `name` to ID tokens
- Token introspection, token revocation, `/userinfo`, JWKS, OAuth2 and OIDC discovery documents
- Refresh token rotation (`reuseRefreshTokens(false)`) for `payment-service`
- Resource-server chain that maps the `scope`, `roles` and `permissions` claims to Spring Security authorities
- Demo users `alice` (ADMIN, USER) and `bob` (USER), in memory
## Tech Stack
- Java 21
- Spring Boot 3.5.0
- Spring Authorization Server 1.5.0 (`spring-boot-starter-oauth2-authorization-server`)
- Spring Security, Spring JDBC, H2 (in memory)
- JUnit 5, MockMvc, Spring Security Test
## Running
```bash
# Run the server on http://localhost:9000 (no infrastructure needed, H2 is in memory)
mvn spring-boot:run

# Run the tests (no Docker or database needed)
mvn test
```
Get a machine token:
```bash
curl -s -u reporting-job:secret -d grant_type=client_credentials -d scope=read http://localhost:9000/oauth2/token
```
The authorization code flow needs a browser: open `/oauth2/authorize?response_type=code&client_id=spa-frontend&redirect_uri=http://localhost:3000/callback&scope=openid%20read&code_challenge=...&code_challenge_method=S256`, log in as `alice` / `password`, then POST the returned `code` and your `code_verifier` to `/oauth2/token` with `client_id=spa-frontend` and no secret.
### Demo-only credentials
The client secret (`secret`) and the user password (`password`) are demo values read from `authserver.demo.*` (override with `DEMO_CLIENT_SECRET` and `DEMO_USER_PASSWORD`). They are BCrypt-encoded (`{bcrypt}`) when stored. Do not use them outside a demo.
### Signing keys
A new 2048-bit RSA key is generated at every startup, so tokens issued before a restart no longer verify, and the JWKS contains exactly one key. Production needs keys from a keystore or KMS/HSM, and key rotation by publishing the new and the previous key in the same JWK set (the first key signs, all keys verify). This is not implemented here.
### Revocation and JWTs
`/oauth2/revoke` makes `/oauth2/introspect` report `active: false`. The `/api/**` chain validates JWTs locally (signature, expiry, issuer) and does not call the authorization server, so a revoked JWT is still accepted there until it expires. A test documents this. Use short lifetimes or add a revocation check if you need immediate effect.
## Endpoints
| Endpoint | Description |
|----------|-------------|
| GET /oauth2/authorize | Authorization endpoint (login required) |
| POST /oauth2/token | Token endpoint: `authorization_code`, `refresh_token`, `client_credentials` |
| POST /oauth2/introspect | Token introspection (client authentication required) |
| POST /oauth2/revoke | Token revocation (client authentication required) |
| GET /oauth2/jwks | Public signing keys |
| GET /userinfo | OIDC user info (bearer token with `openid` scope) |
| GET /.well-known/oauth-authorization-server | OAuth2 metadata |
| GET /.well-known/openid-configuration | OIDC discovery document |
| GET /api/public/health | Resource server: no token needed |
| GET /api/whoami | Resource server: any valid token; echoes `sub`, `roles`, `permissions`, `tenant_id` |
| GET /api/payments | Resource server: needs `payments:read` permission or ADMIN role |
| GET /api/admin/users | Resource server: needs ADMIN role |
## What the tests cover
27 tests, all without Docker, using MockMvc against the full application context:
- `client_credentials`: token issued, custom claims decoded, signature verified against `/oauth2/jwks`, tampered token fails verification, introspection then revocation, unknown client, wrong secret, unregistered scope, public client and machine client misuse rejected
- `authorization_code` + PKCE: real form login, authorize, code exchange with `code_verifier`, user claims in the access and ID tokens, wrong verifier rejected, code single-use, missing `code_challenge` rejected, unregistered redirect URI rejected, `/userinfo`, refresh token rotation
- Discovery documents and JWKS
- Resource server: 401 without or with a bad token, ADMIN role vs. USER role, machine token via `permissions`, revoked JWT still accepted
The resource server is tested inside the same application context and reuses its `JwtDecoder`. A separate service would instead set `spring.security.oauth2.resourceserver.jwt.issuer-uri`; that setup is not exercised here.
## Not included
Custom login and consent pages (the default generated pages are used and `requireAuthorizationConsent` is false for all demo clients), multi-tenant issuers, a JPA user store, and a persistent signing key.
## Blog Post
Full explanation and walkthrough:
[https://anupamsinha.github.io/posts/spring-authorization-server-build-own-idp/](https://anupamsinha.github.io/posts/spring-authorization-server-build-own-idp/)
