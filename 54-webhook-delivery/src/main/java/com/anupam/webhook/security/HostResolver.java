package com.anupam.webhook.security;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** Resolves a host name to addresses. Injectable so validation can be tested without DNS. */
@FunctionalInterface
public interface HostResolver {

    /** Returns every address the host resolves to. */
    InetAddress[] resolve(String host) throws UnknownHostException;
}
