package com.example.anime.managers;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.anime.models.WatchProgress;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Gestor de progreso de visualización de episodios
 * 
 * Rastrear:
 * - Posición actual de reproducción (en ms)
 * - Duración total
 * - Timestamp del último acceso
 */
public class WatchProgressManager {
    
    private static final String PREFS_NAME = "watch_progress";
    private static final String KEY_PROGRESS_LIST = "progress_list";
    private static final int MAX_ITEMS = 30;
    
    private final SharedPreferences prefs;
    private final Gson gson;
    
    public WatchProgressManager(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.gson = new Gson();
    }
    
    /**
     * Actualiza el progreso de un episodio
     */
    public void updateProgress(String url, String animeTitle, String episodeNumber, 
                              long progressMs, long durationMs, String posterUrl) {
        
        List<WatchProgress> list = getProgressList();
        
        // Buscar si ya existe
        for (WatchProgress item : list) {
            if (item.url.equals(url)) {
                item.progressMs = progressMs;
                item.durationMs = durationMs;
                item.lastWatchedTime = System.currentTimeMillis();
                item.posterUrl = posterUrl;
                saveProgressList(list);
                return;
            }
        }
        
        // Si no existe, crear nuevo
        WatchProgress newProgress = new WatchProgress(url, animeTitle, episodeNumber);
        newProgress.progressMs = progressMs;
        newProgress.durationMs = durationMs;
        newProgress.posterUrl = posterUrl;
        
        list.add(0, newProgress);  // Agregar al inicio
        
        // Mantener máximo de items
        if (list.size() > MAX_ITEMS) {
            list = list.subList(0, MAX_ITEMS);
        }
        
        saveProgressList(list);
    }
    
    /**
     * Obtiene la lista de progreso ordenada por timestamp (más recientes primero)
     */
    public List<WatchProgress> getProgressList() {
        String json = prefs.getString(KEY_PROGRESS_LIST, "[]");
        Type type = new TypeToken<List<WatchProgress>>() {}.getType();
        List<WatchProgress> list = gson.fromJson(json, type);
        
        if (list == null) {
            list = new ArrayList<>();
        }
        
        // Ordenar por timestamp descendente (más recientes primero)
        Collections.sort(list, (a, b) -> Long.compare(b.lastWatchedTime, a.lastWatchedTime));
        
        return list;
    }
    
    /**
     * Obtiene el progreso específico de una URL
     */
    public WatchProgress getProgress(String url) {
        List<WatchProgress> list = getProgressList();
        for (WatchProgress item : list) {
            if (item.url.equals(url)) {
                return item;
            }
        }
        return null;
    }
    
    /**
     * Obtiene los últimos N items viendo (para "Continuar Viendo")
     */
    public List<WatchProgress> getRecentWatching(int limit) {
        List<WatchProgress> list = getProgressList();
        if (list.size() > limit) {
            list = list.subList(0, limit);
        }
        return list;
    }
    
    /**
     * Guarda lista de progreso
     */
    private void saveProgressList(List<WatchProgress> list) {
        String json = gson.toJson(list);
        prefs.edit().putString(KEY_PROGRESS_LIST, json).apply();
    }
    
    /**
     * Limpia el progreso de un URL
     */
    public void removeProgress(String url) {
        List<WatchProgress> list = getProgressList();
        list.removeIf(item -> item.url.equals(url));
        saveProgressList(list);
    }
    
    /**
     * Limpia todo el progreso
     */
    public void clearAll() {
        prefs.edit().remove(KEY_PROGRESS_LIST).apply();
    }
}
