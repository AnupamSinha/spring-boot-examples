package com.anupam.webhook.security;

import java.net.UnknownHostException;

/** Thrown when a hostname resolves to an address that outbound webhooks may not reach. */
public class BlockedAddressException extends UnknownHostException {

    /** Creates the exception with a message naming the host. */
    public BlockedAddressException(String message) {
        super(message);
    }
}
