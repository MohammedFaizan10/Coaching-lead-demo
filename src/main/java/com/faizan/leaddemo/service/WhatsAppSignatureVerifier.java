package com.faizan.leaddemo.service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Verifies Meta's X-Hub-Signature-256 header.
 *
 * Meta signs every webhook POST with HMAC-SHA256(raw request body) using
 * your app secret, and sends it as:  X-Hub-Signature-256: sha256=<hex>
 * We recompute the same HMAC and compare in constant time. If it does not
 * match, the request did not come from Meta (or the secret is wrong) and
 * we reject it with 403.
 *
 * Important: the HMAC must be computed over the RAW body bytes exactly as
 * received — re-serialising parsed JSON would change the bytes and break it.
 */
public final class WhatsAppSignatureVerifier {

    private WhatsAppSignatureVerifier() {
    }

    public static boolean isValid(byte[] rawBody, String signatureHeader, String appSecret) {
        if (rawBody == null || signatureHeader == null || appSecret == null || appSecret.isBlank()) {
            return false;
        }
        String expected = "sha256=" + hmacSha256Hex(rawBody, appSecret);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.trim().getBytes(StandardCharsets.UTF_8));
    }

    public static String hmacSha256Hex(byte[] rawBody, String appSecret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(rawBody));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not compute HMAC-SHA256", ex);
        }
    }
}
