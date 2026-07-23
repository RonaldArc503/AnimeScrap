package com.example.anime.utils;

import android.content.Context;
import android.util.Log;

import com.example.anime.models.AnimeItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class UnifiedCacheManager {

    private static final String TAG = "UnifiedCacheManager";

    private final Context context;
    private final LocalJsonCacheManager localJsonCache;

    // In-memory cache (HOT storage) — thread-safe
    private final Map<String, CacheEntry> memoryCache = new ConcurrentHashMap<>();
    private static final long MEMORY_CACHE_TTL_MS = 30 * 60 * 1000;

    private static volatile UnifiedCacheManager INSTANCE;

    private UnifiedCacheManager(Context context) {
        this.context = context.getApplicationContext();
        this.localJsonCache = LocalJsonCacheManager.getInstance(context);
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
     * 1. Memoria (HOT — más rápido)
     * 2. SharedPreferences via LocalJsonCacheManager (WARM — entre sesiones)
     * 3. null (no existe)
     */
    public List<AnimeItem> getFromCache(String key) {
        CacheEntry entry = memoryCache.get(key);
        if (entry != null && !entry.isExpired()) {
            Log.d(TAG, "Cache HIT (memory): " + key);
            return copyItems(entry.data);
        }

        List<AnimeItem> diskItems = localJsonCache.getAnimeItemList(key);
        if (diskItems != null && !diskItems.isEmpty()) {
            Log.d(TAG, "Cache HIT (disk): " + key);
            memoryCache.put(key, new CacheEntry(diskItems, MEMORY_CACHE_TTL_MS));
            return copyItems(diskItems);
        }

        Log.d(TAG, "Cache MISS: " + key);
        return null;
    }

    /**
     * Guarda en caché a todos los niveles:
     * - Memoria (HOT): acceso rápido inmediato
     * - SharedPreferences via LocalJsonCacheManager (WARM): persistencia entre sesiones
     */
    public void putInCache(String key, List<AnimeItem> data, long ttlMs) {
        List<AnimeItem> safeCopy = copyItems(data);
        memoryCache.put(key, new CacheEntry(safeCopy, Math.min(ttlMs, MEMORY_CACHE_TTL_MS)));
        localJsonCache.putAnimeItemList(key, safeCopy, ttlMs);
        Log.d(TAG, "Cached to memory+disk: " + key);
    }

    /**
     * Invalida caché en todos los niveles
     */
    public void invalidateCache(String key) {
        memoryCache.remove(key);
        localJsonCache.invalidate(key);
        Log.d(TAG, "Cache invalidated: " + key);
    }

    /**
     * Limpia TODO el caché en memoria
     */
    public void clearAllMemoryCache() {
        memoryCache.clear();
        Log.d(TAG, "All memory cache cleared");
    }

    private static List<AnimeItem> copyItems(List<AnimeItem> source) {
        if (source == null) return new ArrayList<>();
        List<AnimeItem> copy = new ArrayList<>(source.size());
        for (AnimeItem item : source) {
            if (item == null) continue;
            AnimeItem clone = new AnimeItem(
                    item.getTitulo(),
                    item.getEpisodio(),
                    item.getImagenUrl(),
                    item.getDetailUrl(),
                    item.getDayOfWeek()
            );
            clone.setAnime(item.isAnime());
            clone.setHasLatino(item.isHasLatino());
            clone.setDublado(item.isDublado());
            clone.setFuente(item.getFuente());
            clone.setSinopsis(item.getSinopsis());
            clone.setSeasonUrls(item.getSeasonUrls());
            copy.add(clone);
        }
        return copy;
    }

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
