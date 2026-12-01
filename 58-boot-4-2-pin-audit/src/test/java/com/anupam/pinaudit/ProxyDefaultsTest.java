package com.anupam.pinaudit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** Starts the real embedded Tomcat and prints what Boot 4.2.0 does behind a proxy by default. */
class ProxyDefaultsTest {

    private static String redirectLocation(String... args) throws Exception {
        String[] all = new String[args.length + 1];
        all[0] = "--server.port=0";
        System.arraycopy(args, 0, all, 1, args.length);
        try (ConfigurableApplicationContext ctx = new SpringApplicationBuilder(PinAuditApplication.class)
                .web(WebApplicationType.SERVLET)
                .run(all)) {
            String port = ctx.getEnvironment().getProperty("local.server.port");
            HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/old"))
                    .header("X-Forwarded-Prefix", "/api")
                    .header("X-Forwarded-Host", "shop.example.com")
                    .header("X-Forwarded-Proto", "https")
                    .build();
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            return response.headers().firstValue("Location").orElse("<none>");
        }
    }

    @Test
    void redirectDefaultsBehindProxy() throws Exception {
        String defaults = redirectLocation("--server.request.header.forwarded.strategy=web-server");
        String absolute = redirectLocation("--server.request.header.forwarded.strategy=web-server",
                "--server.tomcat.servlet.use-relative-redirects=false");
        System.out.println("PIN-AUDIT default                    Location=" + defaults);
        System.out.println("PIN-AUDIT use-relative-redirects=false Location=" + absolute);
        assertThat(defaults).isNotEqualTo(absolute);
    }

    @Test
    void tomcatRejectsUsePrefix() {
        assertThatThrownBy(() -> redirectLocation("--server.request.header.forwarded.strategy=web-server",
                "--server.request.header.forwarded.use-prefix=true"))
                .hasStackTraceContaining("Tomcat does not support RFC 7239 or 'prefix' forwarded header");
    }
}
