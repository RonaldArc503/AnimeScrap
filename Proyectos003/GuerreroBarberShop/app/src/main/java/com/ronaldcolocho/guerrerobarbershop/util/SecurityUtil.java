package com.ronaldcolocho.guerrerobarbershop.util;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

/**
 * Security utilities for QR token generation and expiration validation.
 */
public final class SecurityUtil {

    private static final long QR_EXPIRATION_MINUTES = 5;
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);

    private SecurityUtil() {}

    /**
     * Generate a unique QR token containing user info and expiration.
     * Returns a JSON string with uid, nombre, fecha, hora, token, expira.
     */
    public static String generateQRPayload(String uid, String nombre) {
        String now = DATE_FMT.format(new Date());
        String token = UUID.randomUUID().toString();
        long expiresAt = System.currentTimeMillis() + (QR_EXPIRATION_MINUTES * 60 * 1000);
        return "{"
                + "\"uid\":\"" + escapeJson(uid) + "\","
                + "\"nombre\":\"" + escapeJson(nombre) + "\","
                + "\"fecha\":\"" + escapeJson(now.substring(0, 10)) + "\","
                + "\"hora\":\"" + escapeJson(now.substring(11)) + "\","
                + "\"token\":\"" + escapeJson(token) + "\","
                + "\"expiracion\":" + expiresAt
                + "}";
    }

    /**
     * Check if the QR token has expired based on the expiration timestamp.
     */
    public static boolean isExpired(long expirationTimestamp) {
        return System.currentTimeMillis() > expirationTimestamp;
    }

    /**
     * Generate a short SHA-256 hash for internal use (not the QR token).
     */
    public static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes());
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            return value;
        }
    }

    private static String escapeJson(String value) {
        if (value == null) return "";
        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}