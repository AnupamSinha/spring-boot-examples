package com.anupam.authserver.config;

import java.time.Duration;
import java.util.UUID;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Component;

/**
 * Seeds three demo clients into the client repository at startup (skipped for clients that
 * already exist). The secrets come from {@link DemoProperties} and are BCrypt-encoded before
 * they are stored. They are demo values only.
 */
@Component
public class ClientRegistrationInitializer implements ApplicationRunner {

    /** Confidential client ({@code authorization_code}, {@code refresh_token}, {@code client_credentials}). */
    public static final String PAYMENT_SERVICE = "payment-service";
    /** Public client; PKCE is mandatory. */
    public static final String SPA_FRONTEND = "spa-frontend";
    /** Machine-to-machine client ({@code client_credentials} only). */
    public static final String REPORTING_JOB = "reporting-job";
    /** Name of the client setting that carries the tenant ID of a machine client. */
    public static final String TENANT_SETTING = "tenant_id";

    private final RegisteredClientRepository clients;
    private final PasswordEncoder passwordEncoder;
    private final DemoProperties props;

    /**
     * Creates the initializer.
     *
     * @param clients         where clients are stored
     * @param passwordEncoder encoder for client secrets
     * @param props           demo credentials
     */
    public ClientRegistrationInitializer(RegisteredClientRepository clients,
                                         PasswordEncoder passwordEncoder, DemoProperties props) {
        this.clients = clients;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
    }

    @Override
    public void run(ApplicationArguments args) {
        saveIfMissing(paymentService());
        saveIfMissing(spaFrontend());
        saveIfMissing(reportingJob());
    }

    private void saveIfMissing(RegisteredClient client) {
        if (clients.findByClientId(client.getClientId()) == null) {
            clients.save(client);
        }
    }

    private RegisteredClient paymentService() {
        return RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(PAYMENT_SERVICE)
                .clientSecret(passwordEncoder.encode(props.demo().clientSecret()))
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .redirectUri("http://localhost:8080/login/oauth2/code/payment-service")
                .scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE).scope(OidcScopes.EMAIL)
                .scope("read").scope("write").scope("admin")
                .clientSettings(ClientSettings.builder()
                        .requireAuthorizationConsent(false)
                        .setting(TENANT_SETTING, "acme")
                        .build())
                .tokenSettings(TokenSettings.builder()
                        .accessTokenFormat(OAuth2TokenFormat.SELF_CONTAINED)
                        .accessTokenTimeToLive(Duration.ofMinutes(15))
                        .refreshTokenTimeToLive(Duration.ofDays(7))
                        .reuseRefreshTokens(false)
                        .build())
                .build();
    }

    private RegisteredClient spaFrontend() {
        return RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(SPA_FRONTEND)
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                // No refresh_token grant: Spring Authorization Server never issues refresh tokens to
                // public clients (ClientAuthenticationMethod.NONE). Use short-lived access tokens
                // and re-run the authorization code flow instead.
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost:3000/callback")
                .scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE).scope(OidcScopes.EMAIL)
                .scope("read").scope("write")
                .clientSettings(ClientSettings.builder()
                        .requireProofKey(true)
                        .requireAuthorizationConsent(false)
                        .build())
                .tokenSettings(TokenSettings.builder()
                        .accessTokenTimeToLive(Duration.ofMinutes(15))
                        .build())
                .build();
    }

    private RegisteredClient reportingJob() {
        return RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(REPORTING_JOB)
                .clientSecret(passwordEncoder.encode(props.demo().clientSecret()))
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .scope("read")
                .clientSettings(ClientSettings.builder().setting(TENANT_SETTING, "acme").build())
                .tokenSettings(TokenSettings.builder()
                        .accessTokenTimeToLive(Duration.ofMinutes(5))
                        .build())
                .build();
    }
}
