package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

/** Guarda el progreso (posición en ms) de cada episodio por URL */
public class ProgressManager {

    private static final String PREFS = "episode_progress";
    private static final String TAG = "ProgressManager";

    private ProgressManager() {}

    /**
     * Guarda el progreso actual de un episodio
     * @param ctx Context
     * @param url URL del episodio
     * @param currentMs Posición actual en ms
     * @param durationMs Duración total en ms
     */
    public static void saveProgress(Context ctx, String url, long currentMs, long durationMs) {
        if (url == null || url.isEmpty() || durationMs <= 0) return;
        
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        // Guardar en formato "currentMs,durationMs"
        String progress = currentMs + "," + durationMs;
        int percent = (int) ((currentMs * 100) / durationMs);
        prefs.edit().putString(url, progress).apply();
        Log.d(TAG, "saveProgress: url=" + url + ", percent=" + percent + "%, currentMs=" + currentMs + ", durationMs=" + durationMs);
    }

    /**
     * Obtiene el progreso de un episodio
     * @param ctx Context
     * @param url URL del episodio
     * @return Porcentaje (0-100) del episodio visto, o -1 si no hay progreso
     */
    public static int getProgressPercent(Context ctx, String url) {
        if (url == null || url.isEmpty()) {
            Log.d(TAG, "getProgressPercent: URL is null or empty");
            return -1;
        }
        
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String progress = prefs.getString(url, null);
        
        if (progress == null) {
            Log.d(TAG, "getProgressPercent: No progress found for url=" + url);
            return -1;
        }
        
        try {
            String[] parts = progress.split(",");
            if (parts.length != 2) return -1;
            
            long currentMs = Long.parseLong(parts[0]);
            long durationMs = Long.parseLong(parts[1]);
            
            if (durationMs <= 0) return -1;
            
            int percent = (int) ((currentMs * 100) / durationMs);
            percent = Math.min(percent, 100);  // Max 100%
            Log.d(TAG, "getProgressPercent: url=" + url + ", percent=" + percent + "%");
            return percent;
        } catch (Exception e) {
            Log.e(TAG, "getProgressPercent error: " + e.getMessage());
            return -1;
        }
    }

    /**
     * Limpia el progreso de un episodio (cuando se marca como completado)
     */
    public static void clearProgress(Context ctx, String url) {
        if (url == null || url.isEmpty()) return;
        
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().remove(url).apply();
    }
}
