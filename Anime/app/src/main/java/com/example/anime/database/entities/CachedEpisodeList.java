package com.example.anime.database.entities;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

/**
 * Room entity for caching episode lists
 * TTL: 12 hours (episodes can change)
 */
@Entity(tableName = "cached_episode_lists")
public class CachedEpisodeList {
    
    @PrimaryKey
    @NonNull
    public String animeDetailUrl;
    
    public String animeTitle;
    public String jsonServersData; // Serialized list of Server objects
    public long cachedAt;
    public String source; // "jkanime", "latinoyt", etc.
    
    private static final long CACHE_TTL_MS = 12 * 60 * 60 * 1000L;
    
    public CachedEpisodeList() {
    }
    
    @Ignore
    
    public CachedEpisodeList(String animeDetailUrl, String animeTitle, 
                             String jsonServersData, String source) {
        this.animeDetailUrl = animeDetailUrl;
        this.animeTitle = animeTitle;
        this.jsonServersData = jsonServersData;
        this.source = source;
        this.cachedAt = System.currentTimeMillis();
    }
    
    public boolean isExpired() {
        return System.currentTimeMillis() - cachedAt > CACHE_TTL_MS;
    }
    
    public boolean isValid() {
        return !isExpired() && jsonServersData != null && !jsonServersData.isEmpty();
    }
}
