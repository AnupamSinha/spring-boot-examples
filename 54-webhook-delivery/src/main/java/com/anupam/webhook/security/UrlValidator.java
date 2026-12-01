package com.anupam.webhook.security;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

/** Validates webhook target URLs: scheme, userinfo, host, and resolved addresses. */
public class UrlValidator {

    private final HostResolver resolver;
    private final boolean allowInsecure;

    /**
     * Creates a validator.
     *
     * @param resolver      host resolver (inject a fake in tests)
     * @param allowInsecure development flag: permit http and private addresses
     */
    public UrlValidator(HostResolver resolver, boolean allowInsecure) {
        this.resolver = resolver;
        this.allowInsecure = allowInsecure;
    }

    /** Checks syntax, scheme, host and userinfo without any DNS lookup. */
    public URI validateFormat(String url) {
        URI uri;
        try {
            uri = new URI(url == null ? "" : url.trim());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Invalid URL: " + e.getReason(), e);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        boolean schemeOk = scheme.equals("https") || (allowInsecure && scheme.equals("http"));
        if (!schemeOk) {
            throw new IllegalArgumentException("URL must use https");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("URL must not contain credentials");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("URL must have a host");
        }
        return uri;
    }

    /** Full check used at subscription time: format plus every resolved address. */
    public URI validate(String url) {
        URI uri = validateFormat(url);
        if (allowInsecure) {
            return uri;
        }
        String host = uri.getHost();
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        InetAddress[] addresses;
        try {
            addresses = resolver.resolve(host);
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Host cannot be resolved: " + host, e);
        }
        if (addresses == null || addresses.length == 0) {
            throw new IllegalArgumentException("Host cannot be resolved: " + host);
        }
        for (InetAddress address : addresses) {
            if (AddressGuard.isBlocked(address)) {
                throw new IllegalArgumentException("URL resolves to a blocked address");
            }
        }
        return uri;
    }
}
