package com.anupam.webhook.config;

import com.anupam.webhook.security.SafeDnsResolver;
import com.anupam.webhook.security.UrlValidator;
import java.net.InetAddress;
import java.time.Clock;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Wires the SSRF-hardened HTTP client and shared infrastructure beans. */
@Configuration
public class WebhookHttpConfig {

    /** Wall clock used for signing and verification. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** URL validator used when subscriptions are registered and again before each delivery. */
    @Bean
    UrlValidator urlValidator(WebhookProperties props) {
        return new UrlValidator(InetAddress::getAllByName, props.allowInsecureTargets());
    }

    /**
     * RestClient with connect and read timeouts, no redirects, no automatic retries,
     * and a DNS resolver that rejects private addresses at connect time.
     */
    @Bean
    RestClient webhookRestClient(WebhookProperties props) {
        PoolingHttpClientConnectionManager connections = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(new SafeDnsResolver(props.allowInsecureTargets()))
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(Timeout.ofSeconds(3))
                        .setSocketTimeout(Timeout.ofSeconds(10))
                        .build())
                .build();

        CloseableHttpClient http = HttpClients.custom()
                .setConnectionManager(connections)
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectionRequestTimeout(Timeout.ofSeconds(3))
                        .setResponseTimeout(Timeout.ofSeconds(10))
                        .build())
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .build();

        return RestClient.builder()
                .requestFactory(new HttpComponentsClientHttpRequestFactory(http))
                .build();
    }
}
