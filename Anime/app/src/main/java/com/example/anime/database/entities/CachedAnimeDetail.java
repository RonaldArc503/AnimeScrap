package com.example.anime.database.entities;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Room entity for caching anime detail pages
 * TTL: 24 hours
 */
@Entity(tableName = "cached_anime_details", indices = {
    @Index("detailUrl"),  // FIX: Índice para búsquedas rápidas by URL (evita FULL TABLE SCAN)
    @Index("cachedAt")    // FIX: Índice para queries de expiración
})
public class CachedAnimeDetail {
    
    @PrimaryKey
    @NonNull
    public String detailUrl;
    
    public String title;
    public String posterUrl;
    public String synopsis;
    public String jsonData; // Full JSON serialization for restoration
    
    public long cachedAt; // Timestamp when cached
    public String source; // "jkanime", "latinoyt", "animev1", "animeav1"
    
    // Static TTL: 24 hours
    private static final long CACHE_TTL_MS = 24 * 60 * 60 * 1000L;
    
    public CachedAnimeDetail() {
    }
    
    @Ignore
    public CachedAnimeDetail(String detailUrl, String title, String posterUrl, 
                             String synopsis, String jsonData, String source) {
        this(detailUrl, title, posterUrl, synopsis, jsonData, source, System.currentTimeMillis());
    }

    @Ignore
    public CachedAnimeDetail(String detailUrl, String title, String posterUrl, 
                             String synopsis, String jsonData, String source, long cachedAt) {
        this.detailUrl = detailUrl;
        this.title = title;
        this.posterUrl = posterUrl;
        this.synopsis = synopsis;
        this.jsonData = jsonData;
        this.source = source;
        this.cachedAt = cachedAt > 0 ? cachedAt : System.currentTimeMillis();
    }
    
    public boolean isExpired() {
        return System.currentTimeMillis() - cachedAt > CACHE_TTL_MS;
    }
    
    public boolean isValid() {
        return !isExpired() && jsonData != null && !jsonData.isEmpty();
    }
}
