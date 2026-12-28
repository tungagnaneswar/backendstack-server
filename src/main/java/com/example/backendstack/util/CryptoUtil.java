package com.example.backendstack.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Cryptographic hashing and constant-time HMAC-SHA256 helpers.
 */
public final class CryptoUtil {

    private static final HexFormat HEX = HexFormat.of();

    private CryptoUtil() {
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HEX.formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public static byte[] hmacSha256(String secret, byte[] payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(payload);
        } catch (Exception ex) {
            throw new IllegalStateException("HmacSHA256 unavailable", ex);
        }
    }

    public static String hmacSha256Hex(String secret, byte[] payload) {
        return HEX.formatHex(hmacSha256(secret, payload));
    }

    public static byte[] parseHex(String hex) {
        return HEX.parseHex(hex);
    }
}
