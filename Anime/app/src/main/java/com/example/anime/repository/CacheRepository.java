package com.example.anime.repository;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.bumptech.glide.Glide;

import com.example.anime.database.CacheDatabase;
import com.example.anime.database.entities.CachedAnimeDetail;
import com.example.anime.database.entities.CachedEpisodeList;
import com.example.anime.database.entities.CachedSchedule;
import com.example.anime.database.entities.CachedSearchResult;
import com.example.anime.network.TrustAllOkHttpClient;
import com.example.anime.utils.LocalJsonCacheManager;
import com.example.anime.utils.UnifiedCacheManager;

import java.io.File;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Central repository for cache operations.
 */
public class CacheRepository {

    private static final String TAG = "CacheRepository";

    private final CacheDatabase database;
    private final Context context;
    private final ExecutorService ioExecutor;

    private static volatile CacheRepository INSTANCE;

    private CacheRepository(Context context) {
        this.context = context.getApplicationContext();
        this.database = CacheDatabase.getInstance(this.context);
        this.ioExecutor = Executors.newSingleThreadExecutor();
    }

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

    public CachedAnimeDetail peekAnimeDetail(String detailUrl) {
        try {
            return database.cachedAnimeDetailDao().findByUrl(detailUrl);
        } catch (Exception e) {
            Log.e(TAG, "Error peeking anime detail from cache: " + e.getMessage());
            return null;
        }
    }

    public void cacheAnimeDetail(String detailUrl, String title, String posterUrl,
                                 String synopsis, String jsonData, String source) {
        cacheAnimeDetail(detailUrl, title, posterUrl, synopsis, jsonData, source, System.currentTimeMillis());
    }

    public void cacheAnimeDetail(String detailUrl, String title, String posterUrl,
                                 String synopsis, String jsonData, String source, long cachedAt) {
        try {
            CachedAnimeDetail cached = new CachedAnimeDetail(detailUrl, title, posterUrl,
                    synopsis, jsonData, source, cachedAt);
            database.cachedAnimeDetailDao().insert(cached);
            Log.d(TAG, "Cached anime detail: " + detailUrl + " (at=" + cached.cachedAt + ")");
        } catch (Exception e) {
            Log.e(TAG, "Error caching anime detail: " + e.getMessage());
        }
    }

    public void cacheAnimeDetailAsync(String detailUrl, String title, String posterUrl,
                                      String synopsis, String jsonData, String source,
                                      Runnable onComplete) {
        cacheAnimeDetailAsync(detailUrl, title, posterUrl, synopsis, jsonData, source, System.currentTimeMillis(), onComplete);
    }

    public void cacheAnimeDetailAsync(String detailUrl, String title, String posterUrl,
                                      String synopsis, String jsonData, String source,
                                      long cachedAt, Runnable onComplete) {
        ioExecutor.execute(() -> {
            cacheAnimeDetail(detailUrl, title, posterUrl, synopsis, jsonData, source, cachedAt);
            if (onComplete != null) onComplete.run();
        });
    }

    public void deleteAnimeDetail(String detailUrl) {
        try {
            database.cachedAnimeDetailDao().deleteByUrl(detailUrl);
        } catch (Exception e) {
            Log.e(TAG, "Error deleting anime detail: " + e.getMessage());
        }
    }

    // ==================== EPISODE LIST CACHE ====================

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

    public void cacheEpisodeListAsync(String animeDetailUrl, String animeTitle,
                                      String jsonServersData, String source,
                                      Runnable onComplete) {
        ioExecutor.execute(() -> {
            cacheEpisodeList(animeDetailUrl, animeTitle, jsonServersData, source);
            if (onComplete != null) onComplete.run();
        });
    }

    public void deleteEpisodeList(String animeDetailUrl) {
        try {
            database.cachedEpisodeListDao().deleteByAnimeUrl(animeDetailUrl);
        } catch (Exception e) {
            Log.e(TAG, "Error deleting episode list: " + e.getMessage());
        }
    }

    // ==================== SEARCH CACHE ====================

    public CachedSearchResult getSearchResults(String query, String source) {
        try {
            String safeQuery = normalizeQuery(query);
            String safeSource = normalizeSource(source);
            CachedSearchResult cached = database.cachedSearchResultDao()
                    .findByQueryAndSource(safeQuery, safeSource);
            if (cached != null && cached.isValid()) {
                Log.d(TAG, "Cache HIT for search: " + safeQuery + " (source: " + safeSource + ")");
                return cached;
            } else if (cached != null) {
                Log.d(TAG, "Cache EXPIRED for search: " + safeQuery);
                deleteSearchResults(safeQuery, safeSource);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error retrieving search results from cache: " + e.getMessage());
        }
        return null;
    }

    public void cacheSearchResults(String query, String source, String jsonResults) {
        try {
            String safeQuery = normalizeQuery(query);
            String safeSource = normalizeSource(source);
            CachedSearchResult cached = new CachedSearchResult(safeQuery, safeSource, jsonResults);
            database.cachedSearchResultDao().insert(cached);
            Log.d(TAG, "Cached search results for: " + safeQuery + " (" + safeSource + ")");
        } catch (Exception e) {
            Log.e(TAG, "Error caching search results: " + e.getMessage());
        }
    }

    public void cacheSearchResultsAsync(String query, String source, String jsonResults,
                                        Runnable onComplete) {
        ioExecutor.execute(() -> {
            cacheSearchResults(query, source, jsonResults);
            if (onComplete != null) onComplete.run();
        });
    }

    public void deleteSearchResults(String query, String source) {
        try {
            database.cachedSearchResultDao().deleteByQueryAndSource(
                    normalizeQuery(query),
                    normalizeSource(source)
            );
        } catch (Exception e) {
            Log.e(TAG, "Error deleting search results: " + e.getMessage());
        }
    }

    // ==================== SCHEDULE CACHE ====================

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

    public CachedSchedule peekSchedule(String scheduleKey) {
        try {
            return database.cachedScheduleDao().findByKey(scheduleKey);
        } catch (Exception e) {
            Log.e(TAG, "Error peeking schedule from cache: " + e.getMessage());
            return null;
        }
    }

    public void cacheSchedule(String scheduleKey, String jsonScheduleData, String source) {
        try {
            CachedSchedule cached = new CachedSchedule(scheduleKey, jsonScheduleData, source);
            database.cachedScheduleDao().insert(cached);
            Log.d(TAG, "Cached schedule: " + scheduleKey);
        } catch (Exception e) {
            Log.e(TAG, "Error caching schedule: " + e.getMessage());
        }
    }

    public void cacheScheduleAsync(String scheduleKey, String jsonScheduleData, String source,
                                   Runnable onComplete) {
        ioExecutor.execute(() -> {
            cacheSchedule(scheduleKey, jsonScheduleData, source);
            if (onComplete != null) onComplete.run();
        });
    }

    public void deleteSchedule(String scheduleKey) {
        try {
            database.cachedScheduleDao().deleteByKey(scheduleKey);
        } catch (Exception e) {
            Log.e(TAG, "Error deleting schedule: " + e.getMessage());
        }
    }

    // ==================== GENERAL CACHE OPERATIONS ====================

    public void clearAllCache() {
        try {
            database.clearAllCache();
            Log.d(TAG, "Cleared all cache");
        } catch (Exception e) {
            Log.e(TAG, "Error clearing all cache: " + e.getMessage());
        }
    }

    /**
     * Clears only regenerable cache layers. User Room tables, playback progress,
     * favorites, watched episodes and sync queue are intentionally excluded.
     * Call from a worker thread; Glide memory cleanup is posted to the main thread.
     */
    public void clearAllCacheLayers() {
        clearAllCache();
        LocalJsonCacheManager.getInstance(context).clearAll();
        UnifiedCacheManager.getInstance(context).clearAllMemoryCache();
        TrustAllOkHttpClient.clearHttpCache();
        try { Glide.get(context).clearDiskCache(); } catch (Exception e) {
            Log.w(TAG, "Glide disk cache clear failed: " + e.getMessage());
        }
        new Handler(Looper.getMainLooper()).post(() -> {
            try { Glide.get(context).clearMemory(); } catch (Exception ignored) { }
        });
    }

    /** Lightweight internal cache diagnostic; it never reads user-data tables. */
    public String getCacheDiagnostics() {
        return getCacheStats() + ", diskBytes=" + directorySize(context.getCacheDir());
    }

    private static long directorySize(File directory) {
        if (directory == null || !directory.exists()) return 0L;
        if (directory.isFile()) return directory.length();
        long total = 0L;
        File[] children = directory.listFiles();
        if (children != null) for (File child : children) total += directorySize(child);
        return total;
    }

    public void clearExpiredCache() {
        try {
            database.clearExpiredCache();
            Log.d(TAG, "Cleared expired cache entries");
        } catch (Exception e) {
            Log.e(TAG, "Error clearing expired cache: " + e.getMessage());
        }
    }

    public void clearAllCacheAsync(Runnable onComplete) {
        ioExecutor.execute(() -> {
            clearAllCache();
            if (onComplete != null) onComplete.run();
        });
    }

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

    private String normalizeQuery(String query) {
        return query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeSource(String source) {
        return source == null ? "" : source.trim().toLowerCase(Locale.ROOT);
    }
}
