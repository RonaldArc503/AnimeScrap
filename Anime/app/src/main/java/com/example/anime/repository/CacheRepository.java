package com.example.anime.repository;

import android.content.Context;
import android.util.Log;
import com.example.anime.database.AppDatabase;
import com.example.anime.database.entities.CachedAnimeDetail;
import com.example.anime.database.entities.CachedEpisodeList;
import com.example.anime.database.entities.CachedSearchResult;
import com.example.anime.database.entities.CachedSchedule;
import com.example.anime.utils.GsonInstance;  // FIX FASE 2: Singleton Gson
import com.google.gson.Gson;
import java.util.List;

/**
 * Central repository for cache operations
 * Handles all database interactions for caching
 * Non-blocking operations using AsyncTask-like patterns
 */
public class CacheRepository {
    
    private static final String TAG = "CacheRepository";
    
    private final AppDatabase database;
    
    private static volatile CacheRepository INSTANCE;
    
    private CacheRepository(Context context) {
        this.database = AppDatabase.getInstance(context.getApplicationContext());
    }
    
    /**
     * Get singleton instance of CacheRepository
     */
    public static CacheRepository getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (CacheRepository.class) {
                if (INSTANCE == null) {
                    INSTANCE = new CacheRepository(context);
                }
            }
        }
        return INSTANCE;
    }
    
    // ==================== ANIME DETAIL CACHE ====================
    
    /**
     * Get cached anime detail if valid, null otherwise
     */
    public CachedAnimeDetail getAnimeDetail(String detailUrl) {
        try {
            CachedAnimeDetail cached = database.cachedAnimeDetailDao().findByUrl(detailUrl);
            if (cached != null && cached.isValid()) {
                Log.d(TAG, "Cache HIT for anime detail: " + detailUrl);
                return cached;
            } else if (cached != null) {
                Log.d(TAG, "Cache EXPIRED for anime detail: " + detailUrl);
                deleteAnimeDetail(detailUrl);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error retrieving anime detail from cache: " + e.getMessage());
        }
        return null;
    }

    /**
     * Get cached anime detail without TTL validation.
     * Useful for cache-first UI followed by background refresh.
     */
    public CachedAnimeDetail peekAnimeDetail(String detailUrl) {
        try {
            return database.cachedAnimeDetailDao().findByUrl(detailUrl);
        } catch (Exception e) {
            Log.e(TAG, "Error peeking anime detail from cache: " + e.getMessage());
            return null;
        }
    }
    
    /**
     * Cache anime detail (blocking operation)
     */
    public void cacheAnimeDetail(String detailUrl, String title, String posterUrl,
                                  String synopsis, String jsonData, String source) {
        try {
            CachedAnimeDetail cached = new CachedAnimeDetail(detailUrl, title, posterUrl,
                    synopsis, jsonData, source);
            database.cachedAnimeDetailDao().insert(cached);
            Log.d(TAG, "Cached anime detail: " + detailUrl);
        } catch (Exception e) {
            Log.e(TAG, "Error caching anime detail: " + e.getMessage());
        }
    }
    
    /**
     * Cache anime detail (async)
     */
    public void cacheAnimeDetailAsync(String detailUrl, String title, String posterUrl,
                                      String synopsis, String jsonData, String source,
                                      Runnable onComplete) {
        new Thread(() -> {
            cacheAnimeDetail(detailUrl, title, posterUrl, synopsis, jsonData, source);
            if (onComplete != null) onComplete.run();
        }).start();
    }
    
    /**
     * Delete specific anime detail
     */
    public void deleteAnimeDetail(String detailUrl) {
        try {
            database.cachedAnimeDetailDao().deleteByUrl(detailUrl);
        } catch (Exception e) {
            Log.e(TAG, "Error deleting anime detail: " + e.getMessage());
        }
    }
    
    // ==================== EPISODE LIST CACHE ====================
    
    /**
     * Get cached episode list if valid, null otherwise
     */
    public CachedEpisodeList getEpisodeList(String animeDetailUrl) {
        try {
            CachedEpisodeList cached = database.cachedEpisodeListDao().findByAnimeUrl(animeDetailUrl);
            if (cached != null && cached.isValid()) {
                Log.d(TAG, "Cache HIT for episode list: " + animeDetailUrl);
                return cached;
            } else if (cached != null) {
                Log.d(TAG, "Cache EXPIRED for episode list: " + animeDetailUrl);
                deleteEpisodeList(animeDetailUrl);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error retrieving episode list from cache: " + e.getMessage());
        }
        return null;
    }
    
    /**
     * Cache episode list (blocking)
     */
    public void cacheEpisodeList(String animeDetailUrl, String animeTitle,
                                 String jsonServersData, String source) {
        try {
            CachedEpisodeList cached = new CachedEpisodeList(animeDetailUrl, animeTitle,
                    jsonServersData, source);
            database.cachedEpisodeListDao().insert(cached);
            Log.d(TAG, "Cached episode list: " + animeDetailUrl);
        } catch (Exception e) {
            Log.e(TAG, "Error caching episode list: " + e.getMessage());
        }
    }
    
    /**
     * Cache episode list (async)
     */
    public void cacheEpisodeListAsync(String animeDetailUrl, String animeTitle,
                                      String jsonServersData, String source,
                                      Runnable onComplete) {
        new Thread(() -> {
            cacheEpisodeList(animeDetailUrl, animeTitle, jsonServersData, source);
            if (onComplete != null) onComplete.run();
        }).start();
    }
    
    /**
     * Delete specific episode list
     */
    public void deleteEpisodeList(String animeDetailUrl) {
        try {
            database.cachedEpisodeListDao().deleteByAnimeUrl(animeDetailUrl);
        } catch (Exception e) {
            Log.e(TAG, "Error deleting episode list: " + e.getMessage());
        }
    }
    
    // ==================== SEARCH CACHE ====================
    
    /**
     * Get cached search results if valid, null otherwise
     */
    public CachedSearchResult getSearchResults(String query, String source) {
        try {
            CachedSearchResult cached = database.cachedSearchResultDao()
                    .findByQueryAndSource(query, source);
            if (cached != null && cached.isValid()) {
                Log.d(TAG, "Cache HIT for search: " + query + " (source: " + source + ")");
                return cached;
            } else if (cached != null) {
                Log.d(TAG, "Cache EXPIRED for search: " + query);
                deleteSearchResults(query, source);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error retrieving search results from cache: " + e.getMessage());
        }
        return null;
    }
    
    /**
     * Cache search results (blocking)
     */
    public void cacheSearchResults(String query, String source, String jsonResults) {
        try {
            CachedSearchResult cached = new CachedSearchResult(query, source, jsonResults);
            database.cachedSearchResultDao().insert(cached);
            Log.d(TAG, "Cached search results for: " + query);
        } catch (Exception e) {
            Log.e(TAG, "Error caching search results: " + e.getMessage());
        }
    }
    
    /**
     * Cache search results (async)
     */
    public void cacheSearchResultsAsync(String query, String source, String jsonResults,
                                       Runnable onComplete) {
        new Thread(() -> {
            cacheSearchResults(query, source, jsonResults);
            if (onComplete != null) onComplete.run();
        }).start();
    }
    
    /**
     * Delete specific search result
     */
    public void deleteSearchResults(String query, String source) {
        try {
            database.cachedSearchResultDao().deleteByQueryAndSource(query, source);
        } catch (Exception e) {
            Log.e(TAG, "Error deleting search results: " + e.getMessage());
        }
    }
    
    // ==================== SCHEDULE CACHE ====================
    
    /**
     * Get cached schedule if valid, null otherwise
     */
    public CachedSchedule getSchedule(String scheduleKey) {
        try {
            CachedSchedule cached = database.cachedScheduleDao().findByKey(scheduleKey);
            if (cached != null && cached.isValid()) {
                Log.d(TAG, "Cache HIT for schedule: " + scheduleKey);
                return cached;
            } else if (cached != null) {
                Log.d(TAG, "Cache EXPIRED for schedule: " + scheduleKey);
                deleteSchedule(scheduleKey);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error retrieving schedule from cache: " + e.getMessage());
        }
        return null;
    }

    /**
     * Get cached schedule without TTL validation.
     */
    public CachedSchedule peekSchedule(String scheduleKey) {
        try {
            return database.cachedScheduleDao().findByKey(scheduleKey);
        } catch (Exception e) {
            Log.e(TAG, "Error peeking schedule from cache: " + e.getMessage());
            return null;
        }
    }
    
    /**
     * Cache schedule (blocking)
     */
    public void cacheSchedule(String scheduleKey, String jsonScheduleData, String source) {
        try {
            CachedSchedule cached = new CachedSchedule(scheduleKey, jsonScheduleData, source);
            database.cachedScheduleDao().insert(cached);
            Log.d(TAG, "Cached schedule: " + scheduleKey);
        } catch (Exception e) {
            Log.e(TAG, "Error caching schedule: " + e.getMessage());
        }
    }
    
    /**
     * Cache schedule (async)
     */
    public void cacheScheduleAsync(String scheduleKey, String jsonScheduleData, String source,
                                  Runnable onComplete) {
        new Thread(() -> {
            cacheSchedule(scheduleKey, jsonScheduleData, source);
            if (onComplete != null) onComplete.run();
        }).start();
    }
    
    /**
     * Delete specific schedule
     */
    public void deleteSchedule(String scheduleKey) {
        try {
            database.cachedScheduleDao().deleteByKey(scheduleKey);
        } catch (Exception e) {
            Log.e(TAG, "Error deleting schedule: " + e.getMessage());
        }
    }
    
    // ==================== GENERAL CACHE OPERATIONS ====================
    
    /**
     * Clear all cache data
     */
    public void clearAllCache() {
        try {
            database.clearAllCache();
            Log.d(TAG, "Cleared all cache");
        } catch (Exception e) {
            Log.e(TAG, "Error clearing all cache: " + e.getMessage());
        }
    }
    
    /**
     * Clear only expired entries (should be called on app startup)
     */
    public void clearExpiredCache() {
        try {
            database.clearExpiredCache();
            Log.d(TAG, "Cleared expired cache entries");
        } catch (Exception e) {
            Log.e(TAG, "Error clearing expired cache: " + e.getMessage());
        }
    }
    
    /**
     * Clear all cache asynchronously
     */
    public void clearAllCacheAsync(Runnable onComplete) {
        new Thread(() -> {
            clearAllCache();
            if (onComplete != null) onComplete.run();
        }).start();
    }
    
    /**
     * Get cache statistics
     */
    public String getCacheStats() {
        try {
            int animeDetails = database.cachedAnimeDetailDao().getCount();
            int episodeLists = database.cachedEpisodeListDao().getCount();
            int searches = database.cachedSearchResultDao().getCount();
            int schedules = database.cachedScheduleDao().getCount();
            
            return String.format(
                "Cache Stats: Anime Details=%d, Episode Lists=%d, Searches=%d, Schedules=%d",
                animeDetails, episodeLists, searches, schedules
            );
        } catch (Exception e) {
            Log.e(TAG, "Error getting cache stats: " + e.getMessage());
            return "Cache Stats: Unavailable";
        }
    }
}
