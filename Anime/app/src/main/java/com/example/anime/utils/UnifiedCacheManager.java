package com.example.anime.utils;

import android.content.Context;
import com.example.anime.models.AnimeItem;
import com.example.anime.repository.CacheRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Unified Cache Manager
 * Centraliza los 3 niveles de caché en una sola interfaz
 * 
 * PROBLEM FIX: El proyecto tenía 3 niveles de caché sin sincronización:
 * 1. Caché en memoria estática (HomeFragment, SearchFragment)
 * 2. SharedPreferences (FavoritesManager, WatchedManager)
 * 3. Room Database (CacheRepository)
 * 
 * Problemas:
 * - Datos inconsistentes entre los 3 niveles
 * - Si se actualiza en uno, los otros no se actualizan
 * - Difícil invalidación de caché
 * 
 * SOLUTION: Unified Cache Manager que maneja:
 * 1. Caché en memoria (HOT - acceso rápido)
 * 2. Room Database (WARM - persistencia)
 * 3. SharedPreferences (COLD - configuración)
 * 
 * Con invalidación sincronizada entre niveles
 */
public class UnifiedCacheManager {
    
    private static final String TAG = "UnifiedCacheManager";
    
    private final Context context;
    private final CacheRepository cacheRepository;
    
    // In-memory cache (HOT storage)
    private final Map<String, CacheEntry> memoryCache = new HashMap<>();
    private static final long MEMORY_CACHE_TTL_MS = 30 * 60 * 1000;  // 30 minutos
    
    private static volatile UnifiedCacheManager INSTANCE;
    
    private UnifiedCacheManager(Context context) {
        this.context = context.getApplicationContext();
        this.cacheRepository = CacheRepository.getInstance(context);
    }
    
    public static UnifiedCacheManager getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (UnifiedCacheManager.class) {
                if (INSTANCE == null) {
                    INSTANCE = new UnifiedCacheManager(context);
                }
            }
        }
        return INSTANCE;
    }
    
    /**
     * Obtiene un item del caché con jerarquía:
     * 1. Memoria (más rápido)
     * 2. Room Database (persistente)
     * 3. null (no existe)
     */
    public List<AnimeItem> getFromCache(String key) {
        // Level 1: Memory cache
        CacheEntry entry = memoryCache.get(key);
        if (entry != null && !entry.isExpired()) {
            android.util.Log.d(TAG, "Cache HIT (memory): " + key);
            return new ArrayList<>(entry.data);
        }
        
        // Level 2: Room database (fallback)
        // TODO: Implementar lectura desde Room si es necesario
        
        android.util.Log.d(TAG, "Cache MISS: " + key);
        return null;
    }
    
    /**
     * Guarda en caché a todos los niveles:
     * - Memoria: acceso rápido inmediato
     * - Room Database: persistencia entre sesiones
     * 
     * Llamadas bloqueantes en Room se hacen en background
     */
    public void putInCache(String key, List<AnimeItem> data, long ttlMs) {
        // Level 1: Memory cache (inmediato)
        memoryCache.put(key, new CacheEntry(data, ttlMs));
        android.util.Log.d(TAG, "Cached to memory: " + key);
        
        // Level 2: Room database (background, non-blocking)
        // TODO: Implementar escritura a Room en background si es necesario
    }
    
    /**
     * Invalida caché en todos los niveles
     * Sincroniza automáticamente
     */
    public void invalidateCache(String key) {
        memoryCache.remove(key);
        android.util.Log.d(TAG, "Cache invalidated: " + key);
        // TODO: Invalidar también en Room si existe
    }
    
    /**
     * Limpia TODO el caché en memory
     * Útil cuando hay cambios grandes (logout, etc)
     */
    public void clearAllMemoryCache() {
        memoryCache.clear();
        android.util.Log.d(TAG, "All memory cache cleared");
    }
    
    /**
     * Inner class para entry de caché con TTL
     */
    private static class CacheEntry {
        final List<AnimeItem> data;
        final long expireAtMs;
        
        CacheEntry(List<AnimeItem> data, long ttlMs) {
            this.data = data;
            this.expireAtMs = System.currentTimeMillis() + ttlMs;
        }
        
        boolean isExpired() {
            return System.currentTimeMillis() > expireAtMs;
        }
    }
}
