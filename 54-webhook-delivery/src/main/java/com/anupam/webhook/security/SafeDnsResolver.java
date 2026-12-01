package com.anupam.webhook.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.apache.hc.client5.http.DnsResolver;

/**
 * DNS resolver plugged into the HTTP client, so the address that is validated is the address
 * the client connects to. This defeats DNS rebinding between validation and connect.
 */
public final class SafeDnsResolver implements DnsResolver {

    private final boolean allowBlocked;

    /** Creates a resolver; {@code allowBlocked} is the development flag that disables the check. */
    public SafeDnsResolver(boolean allowBlocked) {
        this.allowBlocked = allowBlocked;
    }

    /** Resolves the host and rejects the lookup if any result is a blocked address. */
    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        InetAddress[] addresses = InetAddress.getAllByName(host);
        if (!allowBlocked) {
            for (InetAddress address : addresses) {
                if (AddressGuard.isBlocked(address)) {
                    throw new BlockedAddressException("Blocked address for host " + host);
                }
            }
        }
        return addresses;
    }

    /** Returns the host unchanged; no reverse lookup is performed. */
    @Override
    public String resolveCanonicalHostname(String host) {
        return host;
    }
}
