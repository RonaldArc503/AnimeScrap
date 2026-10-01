package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.data.local.LocalPersistenceManager;

/**
 * Maneja restauración precisa de posiciones de reproducción.
 * Conecta con LocalPersistenceManager (Room) como fuente primaria
 * manteniendo fallback a SharedPreferences históricas.
 */
public class PositionRestorer {
    private static final String TAG = "PositionRestorer";
    private static final String PREFS = "episode_position";
    
    private PositionRestorer() {}
    
    /**
     * Guarda la posición actual del episodio con precisión de milisegundos.
     */
    public static void savePosition(Context ctx, String episodeUrl, long positionMs, long durationMs) {
        if (ctx == null || episodeUrl == null || episodeUrl.isEmpty() || durationMs <= 0) return;
        
        long safePosition = Math.max(0L, Math.min(positionMs, durationMs));
        LocalPersistenceManager lpm = LocalPersistenceManager.getInstance(ctx);
        lpm.executeAsync(() -> lpm.saveEpisodeProgress(episodeUrl, safePosition, durationMs));
        
        // Mantener SharedPreferences en sincronía durante compatibilidad
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            long timestamp = System.currentTimeMillis();
            String data = safePosition + ":" + durationMs + ":" + timestamp;
            prefs.edit().putString(episodeUrl, data).apply();
        } catch (Exception e) {
            Log.w(TAG, "Error writing legacy SharedPreferences position: " + e.getMessage());
        }
        
        Log.d(TAG, "Saved position: " + safePosition + "ms / " + durationMs + "ms for: " + episodeUrl);
    }
    
    /**
     * Restaura la posición guardada del episodio.
     */
    public static long restorePosition(Context ctx, String episodeUrl) {
        if (ctx == null || episodeUrl == null || episodeUrl.isEmpty()) return 0;
        
        // Si no estamos en el hilo principal, podemos consultar Room de forma segura
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            long roomPosition = LocalPersistenceManager.getInstance(ctx).getEpisodeProgressMs(episodeUrl);
            if (roomPosition > 0L) return roomPosition;
        }
        
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String data = prefs.getString(episodeUrl, null);
            if (data == null) {
                return 0;
            }
            
            String[] parts = data.split(":");
            if (parts.length < 2) {
                return 0;
            }
            
            long positionMs = Long.parseLong(parts[0]);
            long durationMs = Long.parseLong(parts[1]);
            
            // Si la posición es muy cercana al final (< 2 segundos), tratar como completado
            if (durationMs > 0 && (durationMs - positionMs) < 2000) {
                clearPosition(ctx, episodeUrl);
                return 0;
            }
            
            return positionMs;
        } catch (Exception e) {
            Log.w(TAG, "Error reading legacy position: " + e.getMessage());
            return 0;
        }
    }
    
    /**
     * Limpia la posición guardada (cuando el episodio se marca como completado).
     */
    public static void clearPosition(Context ctx, String episodeUrl) {
        if (ctx == null || episodeUrl == null || episodeUrl.isEmpty()) return;
        
        LocalPersistenceManager lpm = LocalPersistenceManager.getInstance(ctx);
        lpm.executeAsync(() -> lpm.clearEpisodeProgress(episodeUrl));
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            prefs.edit().remove(episodeUrl).apply();
        } catch (Exception e) {
            Log.w(TAG, "Error clearing legacy position: " + e.getMessage());
        }
    }
    
    /**
     * Obtiene el porcentaje de progreso del episodio (0-100) o -1 si no hay datos.
     */
    public static int getProgressPercent(Context ctx, String episodeUrl) {
        if (ctx == null || episodeUrl == null || episodeUrl.isEmpty()) return -1;
        
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            int roomPercent = LocalPersistenceManager.getInstance(ctx).getEpisodeProgressPercent(episodeUrl);
            if (roomPercent >= 0) return roomPercent;
        }
        
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String data = prefs.getString(episodeUrl, null);
            if (data == null) return -1;
            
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
