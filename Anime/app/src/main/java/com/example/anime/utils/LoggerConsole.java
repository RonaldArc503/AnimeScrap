package com.example.anime.utils;

import android.util.Log;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Logger Console
 * Proporciona logging con niveles y timestamps
 * 
 * PROBLEM FIX FASE 3: Logging sin estructura ni niveles
 * - Sin control de niveles (DEBUG, INFO, WARNING, ERROR)
 * - Sin timestamps
 * - Sin formateo consistente
 * 
 * SOLUTION: Logger centralizado con niveles
 */
public class LoggerConsole {
    
    public enum Level {
        DEBUG(Log.DEBUG, "DEBUG"),
        INFO(Log.INFO, "INFO"),
        WARNING(Log.WARN, "WARNING"),
        ERROR(Log.ERROR, "ERROR");
        
        final int priority;
        final String tag;
        
        Level(int priority, String tag) {
            this.priority = priority;
            this.tag = tag;
        }
    }
    
    private static Level MINIMUM_LEVEL = Level.DEBUG;  // DEBUG=verbose, INFO=normal, ERROR=minimal
    private static final SimpleDateFormat dateFormat = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
    
    /**
     * Establece el nivel mínimo de logging
     * Por defecto DEBUG (muestra todo)
     */
    public static void setMinimumLevel(Level level) {
        MINIMUM_LEVEL = level;
    }
    
    /**
     * Logging DEBUG (más verboso)
     */
    public static void debug(String tag, String message) {
        if (MINIMUM_LEVEL.priority <= Level.DEBUG.priority) {
            String formatted = formatMessage(Level.DEBUG, tag, message);
            Log.d(tag, formatted);
        }
    }
    
    /**
     * Logging INFO (información general)
     */
    public static void info(String tag, String message) {
        if (MINIMUM_LEVEL.priority <= Level.INFO.priority) {
            String formatted = formatMessage(Level.INFO, tag, message);
            Log.i(tag, formatted);
        }
    }
    
    /**
     * Logging WARNING (advertencias)
     */
    public static void warning(String tag, String message) {
        if (MINIMUM_LEVEL.priority <= Level.WARNING.priority) {
            String formatted = formatMessage(Level.WARNING, tag, message);
            Log.w(tag, formatted);
        }
    }
    
    /**
     * Logging WARNING con excepción
     */
    public static void warning(String tag, String message, Exception e) {
        if (MINIMUM_LEVEL.priority <= Level.WARNING.priority) {
            String formatted = formatMessage(Level.WARNING, tag, message + " | " + e.getMessage());
            Log.w(tag, formatted);
        }
    }
    
    /**
     * Logging ERROR (errores)
     */
    public static void error(String tag, String message) {
        if (MINIMUM_LEVEL.priority <= Level.ERROR.priority) {
            String formatted = formatMessage(Level.ERROR, tag, message);
            Log.e(tag, formatted);
        }
    }
    
    /**
     * Logging ERROR con excepción
     */
    public static void error(String tag, String message, Exception e) {
        if (MINIMUM_LEVEL.priority <= Level.ERROR.priority) {
            String formatted = formatMessage(Level.ERROR, tag, message + " | " + e.getMessage());
            Log.e(tag, formatted, e);
        }
    }
    
    /**
     * Formatea el mensaje con timestamp y nivel
     */
    private static String formatMessage(Level level, String tag, String message) {
        String timestamp = dateFormat.format(new Date());
        return String.format("[%s] %s | %s", timestamp, level.tag, message);
    }
}
