package com.example.anime.database.entities;

import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Room entity for caching search results
 * TTL: 7 days (search indexes don't change much)
 * Composite index on (query, source) for quick lookup
 */
@Entity(
    tableName = "cached_search_results",
    indices = {@Index(value = {"query", "source"})}
)
public class CachedSearchResult {
    
    @PrimaryKey(autoGenerate = true)
    public int id;
    
    public String query; // Search query string
    public String source; // "jkanime", "latinoyt", "animev1", "animeav1"
    public String jsonResults; // Serialized list of AnimeItem objects
    public long cachedAt;
    
    private static final long CACHE_TTL_MS = 7 * 24 * 60 * 60 * 1000L; // 7 days
    
    public CachedSearchResult() {
    }
    
    @Ignore
    
    public CachedSearchResult(String query, String source, String jsonResults) {
        this.query = query;
        this.source = source;
        this.jsonResults = jsonResults;
        this.cachedAt = System.currentTimeMillis();
    }
    
    public boolean isExpired() {
        return System.currentTimeMillis() - cachedAt > CACHE_TTL_MS;
    }
    
    public boolean isValid() {
        return !isExpired() && jsonResults != null && !jsonResults.isEmpty();
    }
}
