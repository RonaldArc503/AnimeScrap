package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.data.local.LocalPersistenceManager;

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
        
        int percent = (int) ((currentMs * 100) / durationMs);
        // Room is canonical. The old preferences are intentionally not written again;
        // they remain readable during the compatibility window.
        LocalPersistenceManager.getInstance(ctx).saveEpisodeProgress(url, currentMs, durationMs);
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
        
        return LocalPersistenceManager.getInstance(ctx).getEpisodeProgressPercent(url);
    }

    /**
     * Limpia el progreso de un episodio (cuando se marca como completado)
     */
    public static void clearProgress(Context ctx, String url) {
        if (url == null || url.isEmpty()) return;
        
        LocalPersistenceManager.getInstance(ctx).clearEpisodeProgress(url);
    }
}
