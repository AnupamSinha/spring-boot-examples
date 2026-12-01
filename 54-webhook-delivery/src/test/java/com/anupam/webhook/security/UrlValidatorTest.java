package com.anupam.webhook.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Unit tests for the SSRF guard. Hostnames resolve through a fake resolver, so no DNS is used. */
class UrlValidatorTest {

    private static InetAddress ip(String literal) {
        try {
            return InetAddress.getByName(literal);   // literals never trigger a DNS lookup
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final Map<String, InetAddress[]> DNS = Map.of(
            "public.example.com", new InetAddress[] {ip("93.184.216.34")},
            "internal.example.com", new InetAddress[] {ip("10.0.0.5")},
            "rebind.example.com", new InetAddress[] {ip("93.184.216.34"), ip("127.0.0.1")},
            "metadata.example.com", new InetAddress[] {ip("169.254.169.254")});

    private final HostResolver fake = host -> {
        InetAddress[] found = DNS.get(host);
        if (found != null) {
            return found;
        }
        return new InetAddress[] {InetAddress.getByName(host)};   // IP literal, or fails
    };

    private final UrlValidator validator = new UrlValidator(fake, false);

    @ParameterizedTest
    @ValueSource(strings = {
            "127.0.0.1", "127.1.2.3", "10.0.0.1", "10.255.255.255", "172.16.0.1", "172.31.255.255",
            "192.168.1.1", "169.254.169.254", "169.254.0.1", "0.0.0.0", "0.1.2.3",
            "100.64.0.1", "100.127.255.255", "224.0.0.1",
            "::1", "::", "fe80::1", "fc00::1", "fd12:3456::1", "ff02::1"})
    void blocksNonPublicAddresses(String literal) {
        assertThat(AddressGuard.isBlocked(ip(literal))).as(literal).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"93.184.216.34", "8.8.8.8", "100.63.255.255", "100.128.0.1", "172.32.0.1",
            "2606:4700:4700::1111"})
    void allowsPublicAddresses(String literal) {
        assertThat(AddressGuard.isBlocked(ip(literal))).as(literal).isFalse();
    }

    @Test
    void acceptsPublicHttpsUrl() {
        assertThatCode(() -> validator.validate("https://public.example.com/hooks")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://127.0.0.1/hook",
            "https://10.1.2.3/hook",
            "https://169.254.169.254/latest/meta-data/",
            "https://[::1]/hook",
            "https://[fd00::1]/hook"})
    void rejectsBlockedLiteralTargets(String url) {
        assertThatThrownBy(() -> validator.validate(url))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("blocked");
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://internal.example.com/x", "https://metadata.example.com/x",
            "https://rebind.example.com/x"})
    void rejectsHostnamesResolvingToPrivateAddresses(String url) {
        assertThatThrownBy(() -> validator.validate(url))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("blocked");
    }

    @Test
    void rejectsPlainHttp() {
        assertThatThrownBy(() -> validator.validate("http://public.example.com/x"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("https");
    }

    @Test
    void rejectsCredentialsInUrl() {
        assertThatThrownBy(() -> validator.validate("https://user:pw@public.example.com/x"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("credentials");
    }

    @Test
    void rejectsMissingHostAndGarbage() {
        assertThatThrownBy(() -> validator.validate("https:///path")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> validator.validate("not a url")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> validator.validate(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> validator.validate("ftp://public.example.com/x"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unresolvableHostIsRejected() {
        HostResolver failing = host -> {
            throw new UnknownHostException(host);
        };
        assertThatThrownBy(() -> new UrlValidator(failing, false).validate("https://nope.example.com/"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("resolved");
    }

    @Test
    void devFlagAllowsHttpAndLoopback() {
        UrlValidator dev = new UrlValidator(fake, true);
        assertThatCode(() -> dev.validate("http://127.0.0.1:8081/hook")).doesNotThrowAnyException();
    }

    @Test
    void safeDnsResolverBlocksLoopbackLiteral() {
        assertThatThrownBy(() -> new SafeDnsResolver(false).resolve("127.0.0.1"))
                .isInstanceOf(BlockedAddressException.class);
        assertThatCode(() -> new SafeDnsResolver(true).resolve("127.0.0.1")).doesNotThrowAnyException();
    }
}
