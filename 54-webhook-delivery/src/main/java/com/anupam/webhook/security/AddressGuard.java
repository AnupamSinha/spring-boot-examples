package com.anupam.webhook.security;

import java.net.InetAddress;

/** Decides whether a resolved IP address is off limits for outbound webhook calls. */
public final class AddressGuard {

    private AddressGuard() {
    }

    /**
     * Returns true for loopback, link-local (including the cloud metadata address), site-local,
     * multicast, unspecified, 0.0.0.0/8, carrier-grade NAT (100.64.0.0/10) and IPv6 unique local (fc00::/7).
     */
    public static boolean isBlocked(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress()
                || a.isSiteLocalAddress() || a.isMulticastAddress()) {
            return true;
        }
        byte[] b = a.getAddress();
        if (b.length == 4) {
            int first = b[0] & 0xFF;
            int second = b[1] & 0xFF;
            return first == 0 || (first == 100 && second >= 64 && second <= 127);
        }
        return (b[0] & 0xFE) == 0xFC;
    }
}
