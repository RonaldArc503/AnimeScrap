package com.example.anime.auth;

import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Utilidades de seguridad para derivación de contraseñas.
 * Aplica HMAC-SHA256 con salt determinista (email normalizado) y pepper de aplicación.
 * Permite contraseñas sencillas para el usuario (ej: azul0000) garantizando que
 * dos usuarios con la misma contraseña generen hashes totalmente únicos en Firebase.
 */
public final class AuthSecurityUtils {

    // Pepper interno de aplicación para protección adicional contra rainbow tables
    private static final String APP_PEPPER = "ANIME_RC_SECRET_PEPPER_2024_#V1";

    private AuthSecurityUtils() {}

    /**
     * Genera un hash seguro y único por usuario a partir de su contraseña y correo.
     * 
     * @param email Email del usuario (se usa como salt único tras normalizarlo)
     * @param rawPassword Contraseña ingresada por el usuario (ej. "azul0000")
     * @return Cadena hexadecimal de 64 caracteres lista para Firebase Auth
     */
    public static String hashPassword(String email, String rawPassword) {
        if (rawPassword == null || rawPassword.isEmpty()) {
            return "";
        }

        String normalizedEmail = email != null ? email.trim().toLowerCase() : "";
        String saltKey = normalizedEmail + ":" + APP_PEPPER;

        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec secretKey = new SecretKeySpec(
                    saltKey.getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256"
            );
            mac.init(secretKey);
            byte[] hmacBytes = mac.doFinal(rawPassword.getBytes(StandardCharsets.UTF_8));

            StringBuilder hexString = new StringBuilder(64);
            for (byte b : hmacBytes) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            // En caso excepcional, fallback a la contraseña original
            return rawPassword;
        }
    }
}
