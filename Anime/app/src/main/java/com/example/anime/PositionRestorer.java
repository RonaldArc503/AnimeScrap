package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.data.local.LocalPersistenceManager;

/**
 * Maneja restauración precisa de posiciones de reproducción
 * Sincroniza con ProgressManager y proporciona mejor precisión
 */
public class PositionRestorer {
    private static final String TAG = "PositionRestorer";
    private static final String PREFS = "episode_position";
    
    private PositionRestorer() {}
    
    /**
     * Guarda la posición actual del episodio con precisión de milisegundos
     * @param ctx Context
     * @param episodeUrl URL del episodio
     * @param positionMs Posición en milisegundos
     * @param durationMs Duración total en milisegundos (para validación)
     */
    public static void savePosition(Context ctx, String episodeUrl, long positionMs, long durationMs) {
        if (episodeUrl == null || episodeUrl.isEmpty() || durationMs <= 0) return;
        if (ctx != null) {
            long safePosition = Math.max(0L, Math.min(positionMs, durationMs));
            LocalPersistenceManager.getInstance(ctx).saveEpisodeProgress(episodeUrl, safePosition, durationMs);
            return;
        }
        
        // Validar rango
        positionMs = Math.max(0, Math.min(positionMs, durationMs));
        
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        // Guardar con timestamp para validar si es reciente
        long timestamp = System.currentTimeMillis();
        String data = positionMs + ":" + durationMs + ":" + timestamp;
        prefs.edit().putString(episodeUrl, data).apply();
        
        Log.d(TAG, "Saved position: " + positionMs + "ms / " + durationMs + "ms for: " + episodeUrl);
    }
    
    /**
     * Restaura la posición guardada del episodio
     * @param ctx Context
     * @param episodeUrl URL del episodio
     * @return Posición en milisegundos, o 0 si no hay datos
     */
    public static long restorePosition(Context ctx, String episodeUrl) {
        if (episodeUrl == null || episodeUrl.isEmpty()) return 0;
        long roomPosition = LocalPersistenceManager.getInstance(ctx).getEpisodeProgressMs(episodeUrl);
        if (roomPosition > 0L) return roomPosition;
        
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String data = prefs.getString(episodeUrl, null);
        
        if (data == null) {
            Log.d(TAG, "No saved position for: " + episodeUrl);
            return 0;
        }
        
        try {
            String[] parts = data.split(":");
            if (parts.length < 2) {
                Log.d(TAG, "Invalid saved position data for: " + episodeUrl);
                return 0;
            }
            
            long positionMs = Long.parseLong(parts[0]);
            long durationMs = Long.parseLong(parts[1]);
            
            // Validación: si la posición es muy cercana al final (< 2 segundos), retornar 0
            if (durationMs > 0 && (durationMs - positionMs) < 2000) {
                Log.d(TAG, "Position near end, treating as completed: " + episodeUrl);
                clearPosition(ctx, episodeUrl);
                return 0;
            }
            
            Log.d(TAG, "Restored position: " + positionMs + "ms / " + durationMs + "ms for: " + episodeUrl);
            return positionMs;
        } catch (Exception e) {
            Log.e(TAG, "Error parsing saved position: " + e.getMessage());
            return 0;
        }
    }
    
    /**
     * Limpia la posición guardada (cuando el episodio se marca como completado)
     */
    public static void clearPosition(Context ctx, String episodeUrl) {
        if (episodeUrl == null || episodeUrl.isEmpty()) return;
        if (ctx != null) {
            LocalPersistenceManager.getInstance(ctx).clearEpisodeProgress(episodeUrl);
            return;
        }
        
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().remove(episodeUrl).apply();
        Log.d(TAG, "Cleared position for: " + episodeUrl);
    }
    
    /**
     * Obtiene el porcentaje de progreso del episodio
     * @param ctx Context
     * @param episodeUrl URL del episodio
     * @return Porcentaje (0-100) o -1 si no hay datos
     */
    public static int getProgressPercent(Context ctx, String episodeUrl) {
        if (episodeUrl == null || episodeUrl.isEmpty()) return -1;
        int roomPercent = LocalPersistenceManager.getInstance(ctx).getEpisodeProgressPercent(episodeUrl);
        if (roomPercent >= 0) return roomPercent;
        
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String data = prefs.getString(episodeUrl, null);
        
        if (data == null) return -1;
        
        try {
            String[] parts = data.split(":");
            if (parts.length < 2) return -1;
            
            long positionMs = Long.parseLong(parts[0]);
            long durationMs = Long.parseLong(parts[1]);
            
            if (durationMs <= 0) return -1;
            
            int percent = (int) ((positionMs * 100) / durationMs);
            return Math.min(percent, 100);
        } catch (Exception e) {
            return -1;
        }
    }
}
