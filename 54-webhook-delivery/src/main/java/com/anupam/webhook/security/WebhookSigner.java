package com.anupam.webhook.security;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** Produces HMAC-SHA256 signatures over {@code timestamp.body}. */
@Component
public class WebhookSigner {

    /**
     * Returns {@code v1=<hex>} for the current secret, plus a second {@code v1=<hex>}
     * while a previous secret is still valid.
     */
    public String signatureHeader(String timestamp, String body, String secret, String previousSecret) {
        String signedPayload = timestamp + "." + body;
        String header = "v1=" + hmacHex(secret, signedPayload);
        if (previousSecret != null) {
            header += ",v1=" + hmacHex(previousSecret, signedPayload);
        }
        return header;
    }

    /** Computes the lowercase hex HMAC-SHA256 of {@code data} with {@code secret}. */
    public static String hmacHex(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }
}
