package com.example.anime.utils;

import android.content.Context;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;

/**
 * Centralized Error Handler
 * 
 * PROBLEM FIX FASE 3: Error handling inconsistente
 * - Algunos errores solo tienen log, sin UI feedback
 * - Mensajes no claros para el usuario
 * - Excepciones no se propagan correctamente
 * 
 * SOLUTION: Centralizar handling de errores
 * - Categorizar errores (Network, Parsing, Auth, etc)
 * - Mensajes amigables al usuario
 * - Logging consistente para debugging
 */
public class ErrorHandler {
    
    private static final String TAG = "ErrorHandler";
    
    /**
     * Tipos de errores
     */
    public enum ErrorType {
        NETWORK("Error de Conexión", "No se pudo conectar. Verifica tu internet."),
        PARSING("Error de Datos", "No se pudo procesar la información."),
        TIMEOUT("Tiempo Agotado", "La operación tardó demasiado. Intenta nuevamente."),
        AUTHENTICATION("Error de Autenticación", "Usuario o contraseña incorrectos."),
        SERVER("Error del Servidor", "El servidor no responde. Intenta más tarde."),
        UNKNOWN("Error Desconocido", "Algo salió mal. Intenta nuevamente.");
        
        public final String title;
        public final String message;
        
        ErrorType(String title, String message) {
            this.title = title;
            this.message = message;
        }
    }
    
    /**
     * Manejador de error con Toast
     */
    public static void handleError(Context context, ErrorType type) {
        Toast.makeText(context, type.message, Toast.LENGTH_SHORT).show();
        android.util.Log.e(TAG, type.title + ": " + type.message);
    }
    
    /**
     * Manejador de error con mensaje personalizado
     */
    public static void handleError(Context context, ErrorType type, String customMessage) {
        String message = customMessage != null ? customMessage : type.message;
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
        android.util.Log.e(TAG, type.title + ": " + message);
    }
    
    /**
     * Manejador de error con diálogo
     */
    public static void handleErrorDialog(Context context, ErrorType type, String customMessage) {
        String message = customMessage != null ? customMessage : type.message;
        
        new AlertDialog.Builder(context)
                .setTitle(type.title)
                .setMessage(message)
                .setPositiveButton("OK", (dialog, which) -> dialog.dismiss())
                .show();
        
        android.util.Log.e(TAG, type.title + ": " + message);
    }
    
    /**
     * Detecta tipo de error basado en excepción
     */
    public static ErrorType detectErrorType(Exception e) {
        if (e == null) return ErrorType.UNKNOWN;
        
        String message = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
        
        if (message.contains("timeout") || message.contains("socket timeout")) {
            return ErrorType.TIMEOUT;
        } else if (message.contains("network") || message.contains("connection")) {
            return ErrorType.NETWORK;
        } else if (message.contains("auth") || message.contains("401") || message.contains("403")) {
            return ErrorType.AUTHENTICATION;
        } else if (message.contains("500") || message.contains("502") || message.contains("503")) {
            return ErrorType.SERVER;
        } else if (message.contains("parse") || message.contains("json")) {
            return ErrorType.PARSING;
        }
        
        return ErrorType.UNKNOWN;
    }
    
    /**
     * Manejador completo: detecta tipo y muestra error
     */
    public static void handleException(Context context, Exception e) {
        ErrorType type = detectErrorType(e);
        handleError(context, type, e.getMessage());
    }
}
