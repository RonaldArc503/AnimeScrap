package com.example.anime.data.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.WatchedManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.EpisodeHistoryEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.remote.FirestoreService;
import com.example.anime.data.sync.SyncEngine;
import com.example.anime.data.sync.SyncOperation;
import com.example.anime.data.sync.EpisodeHistoryMerge;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.EpisodeImageUrls;
import androidx.lifecycle.LiveData;

import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Fachada unificada para toda la persistencia local a través de Room.
 * Reemplaza gradualmente a FavoritesManager, WatchedManager, 
 * WatchedHistoryManager, CompletedManager, ProgressManager,
 * ContinueWatchingManager, PositionRestorer y WatchProgressManager.
 * 
 * Operaciones atómicas: usa transacciones de Room.
 * Sync cloud: delega en SyncManager.
 */
public class LocalPersistenceManager {

    private static final String TAG = "LocalPersistenceManager";
    private static final long CONTINUE_SYNC_MIN_INTERVAL_MS = 180_000L;
    private static final long CONTINUE_SYNC_MIN_PROGRESS_DELTA_MS = 120_000L;
    private static final long HISTORY_SYNC_MIN_INTERVAL_MS = 180_000L;
    private static final long HISTORY_SYNC_MIN_PROGRESS_DELTA_MS = 120_000L;
    private static final String PREFS_MIGRATION = "local_persistence_migration";
    private static final String KEY_LEGACY_MIGRATION_V1 = "legacy_user_data_to_room_v1";
    private static volatile LocalPersistenceManager INSTANCE;

    private final AppDatabase database;
    private final Context context;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Map<String, Long> lastContinueSyncAtMs = new ConcurrentHashMap<>();
    private final Map<String, Long> lastContinueSyncProgressMs = new ConcurrentHashMap<>();
    private final Map<String, Integer> lastContinueSyncEpisode = new ConcurrentHashMap<>();
    private final Map<String, Long> lastHistorySyncAtMs = new ConcurrentHashMap<>();
    private final Map<String, Long> lastHistorySyncProgressMs = new ConcurrentHashMap<>();
    private final Map<String, Integer> lastHistorySyncEpisode = new ConcurrentHashMap<>();

    // In-memory L1 cache to serve 0ms UI reads without blocking or violating Room main-thread rules
    private final Map<String, ContinueWatchingEntity> continueWatchingCache = new ConcurrentHashMap<>();
    private final Map<String, Long> episodeProgressCache = new ConcurrentHashMap<>();
    private final Map<String, Long> episodeDurationCache = new ConcurrentHashMap<>();
    private final Map<String, Boolean> watchedEpisodeCache = new ConcurrentHashMap<>();
    private final Map<String, Boolean> favoriteCache = new ConcurrentHashMap<>();
    private final java.util.Set<String> favoriteCanonicalKeys = ConcurrentHashMap.newKeySet();

    private SyncEngine syncEngine;

    private LocalPersistenceManager(Context context) {
        this.context = context.getApplicationContext();
        this.database = AppDatabase.getInstance(context);
        initMemoryCacheAsync();
    }

    public void refreshMemoryCache() {
        if (isMainThread()) {
            initMemoryCacheAsync();
        } else {
            refreshMemoryCacheSync();
        }
    }

    public void refreshMemoryCacheSync() {
        try {
            List<ContinueWatchingEntity> cwList = database.continueWatchingDao().getAll();
            continueWatchingCache.clear();
            for (ContinueWatchingEntity cw : cwList) {
                if (cw != null && cw.getAnimeId() != null) {
                    continueWatchingCache.put(cw.getAnimeId(), cw);
                    String epUrl = cw.getEpisodeUrl();
                    if (epUrl == null || epUrl.trim().isEmpty()) {
                        epUrl = cw.getDetailUrl();
                    }
                    if (epUrl != null) {
                        String clean = WatchedManager.cleanUrl(epUrl);
                        if (!clean.isEmpty()) {
                            episodeProgressCache.put(clean, cw.getProgressMs());
                            episodeDurationCache.put(clean, cw.getDurationMs());
                        }
                    }
                }
            }

            List<WatchHistoryEntity> historyList = database.watchHistoryDao().getAll();
            for (WatchHistoryEntity h : historyList) {
                if (h != null && h.getLastEpisodeUrl() != null) {
                    String clean = WatchedManager.cleanUrl(h.getLastEpisodeUrl());
                    if (!clean.isEmpty()) {
                        Long curP = episodeProgressCache.get(clean);
                        if (curP == null || curP < h.getProgressMs()) {
                            episodeProgressCache.put(clean, h.getProgressMs());
                        }
                        Long curD = episodeDurationCache.get(clean);
                        if (curD == null || curD < h.getDurationMs()) {
                            episodeDurationCache.put(clean, h.getDurationMs());
                        }
                    }
                }
            }

            List<FavoriteAnimeEntity> favList = database.favoriteAnimeDao().getAll();
            favoriteCache.clear();
            favoriteCanonicalKeys.clear();
            for (FavoriteAnimeEntity fav : favList) {
                registerFavoriteKeys(fav);
            }

            List<WatchedEpisodeEntity> watchedList = database.watchedEpisodeDao().getAll();
            watchedEpisodeCache.clear();
            for (WatchedEpisodeEntity w : watchedList) {
                if (w != null && w.getEpisodeUrl() != null) {
                    String clean = WatchedManager.cleanUrl(w.getEpisodeUrl());
                    if (!clean.isEmpty()) {
                        watchedEpisodeCache.put(clean, true);
                    }
                }
            }

            Log.d(TAG, "Memory cache refreshed synchronously: cw=" + continueWatchingCache.size()
                    + ", progress=" + episodeProgressCache.size());
        } catch (Exception e) {
            Log.e(TAG, "Failed to refresh memory cache synchronously", e);
        }
    }

    private void initMemoryCacheAsync() {
        executeAsync(this::refreshMemoryCacheSync);
    }

    private SyncEngine getSyncEngine() {
        if (syncEngine == null) {
            synchronized (this) {
                if (syncEngine == null) {
                    syncEngine = SyncEngine.getInstance(context);
                }
            }
        }
        return syncEngine;
    }

    public static LocalPersistenceManager getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (LocalPersistenceManager.class) {
                if (INSTANCE == null) {
                    INSTANCE = new LocalPersistenceManager(context);
                }
            }
        }
        return INSTANCE;
    }

    public AppDatabase getDatabase() {
        return database;
    }

    /**
     * Runs persistence work away from the main thread. New UI consumers should use this
     * entry point rather than relying on Room's temporary main-thread compatibility mode.
     */
    public void executeAsync(Runnable work) {
        if (work != null) ioExecutor.execute(work);
    }

    private boolean isMainThread() {
        return android.os.Looper.getMainLooper() == android.os.Looper.myLooper();
    }

    /** Callback used by incremental asynchronous readers. */
    public interface ResultCallback<T> {
        void onResult(T value);
    }

    public void getFavoritesAsync(ResultCallback<List<FavoriteAnimeEntity>> callback) {
        executeAsync(() -> {
            List<FavoriteAnimeEntity> result = database.favoriteAnimeDao().getAll();
            if (callback != null) callback.onResult(result);
        });
    }

    public void getWatchHistoryAsync(ResultCallback<List<WatchHistoryEntity>> callback) {
        executeAsync(() -> {
            List<WatchHistoryEntity> result = consolidateWatchHistory(database.watchHistoryDao().getAll());
            if (callback != null) callback.onResult(result);
        });
    }

    /** Lightweight diagnostic for support/debug screens; call through executeAsync. */
    public String getDiagnostics() {
        return "userDbVersion=8"
                + ", favorites=" + database.favoriteAnimeDao().count()
                + ", history=" + database.watchHistoryDao().getAll().size()
                + ", continue=" + database.continueWatchingDao().count()
                + ", watched=" + database.watchedEpisodeDao().count()
                + ", syncPending=" + database.syncQueue().count()
                + ", syncFailed=" + database.syncQueue().countFailed()
                + ", lastSyncError=" + String.valueOf(database.syncQueue().getLastError());
    }

    /**
     * Imports only legacy user data. Preferences remain untouched as a read-only
     * compatibility fallback. The completion marker is written only after the Room
     * transaction succeeds, so retrying after interruption is safe.
     */
    public void migrateLegacyUserDataAsync() {
        executeAsync(this::migrateLegacyUserDataIfNeeded);
    }

    void migrateLegacyUserDataIfNeeded() {
        SharedPreferences marker = context.getSharedPreferences(PREFS_MIGRATION, Context.MODE_PRIVATE);
        if (marker.getBoolean(KEY_LEGACY_MIGRATION_V1, false)) return;

        final List<FavoriteAnimeEntity> favorites = readLegacyFavorites();
        final List<WatchHistoryEntity> history = readLegacyHistory();
        final List<ContinueWatchingEntity> continueWatching = readLegacyContinueWatching();
        final Map<String, long[]> standaloneProgress = readLegacyStandaloneProgress();

        try {
            database.runInTransaction(() -> {
                for (FavoriteAnimeEntity item : favorites) {
                    if (item == null || !isValidUrl(item.getDetailUrl())) continue;
                    FavoriteAnimeEntity existing = database.favoriteAnimeDao().getById(item.getAnimeId());
                    if (existing == null) database.favoriteAnimeDao().insert(item);
                }
                for (WatchHistoryEntity item : history) {
                    if (item == null || !isValidUrl(item.getDetailUrl())) continue;
                    WatchHistoryEntity existing = database.watchHistoryDao().getById(item.getAnimeId());
                    if (existing == null || existing.getUpdatedAt() < item.getUpdatedAt()) {
                        database.watchHistoryDao().insert(item);
                    }
                }
                for (ContinueWatchingEntity item : continueWatching) {
                    if (item == null || !isValidUrl(item.getEpisodeUrl())) continue;
                    ContinueWatchingEntity existing = database.continueWatchingDao().getById(item.getAnimeId());
                    if (existing == null || existing.getUpdatedAt() < item.getUpdatedAt()) {
                        database.continueWatchingDao().insert(item);
                    }
                }
                for (Map.Entry<String, long[]> item : standaloneProgress.entrySet()) {
                    String episodeUrl = item.getKey();
                    String animeUrl = WatchedManager.getAnimeBaseUrl(episodeUrl);
                    if (!isValidUrl(episodeUrl) || !isValidUrl(animeUrl)) continue;
                    long[] values = item.getValue();
                    WatchHistoryEntity existing = database.watchHistoryDao().getById(normalizeUrlToId(animeUrl));
                    if (existing == null) {
                        existing = new WatchHistoryEntity(normalizeUrlToId(animeUrl), "", "", animeUrl, "");
                    }
                    if (existing.getLastEpisodeUrl() == null || existing.getLastEpisodeUrl().isEmpty()
                            || episodeUrl.equals(WatchedManager.cleanUrl(existing.getLastEpisodeUrl()))) {
                        existing.setLastEpisodeUrl(episodeUrl);
                        existing.setEpisodeNumber(WatchedManager.extractEpisodeNumber(episodeUrl));
                        existing.setLastEpisodeNumber(existing.getEpisodeNumber());
                        existing.setProgressMs(Math.max(existing.getProgressMs(), values[0]));
                        existing.setDurationMs(Math.max(existing.getDurationMs(), values[1]));
                        if (existing.getDurationMs() > 0L) {
                            existing.setProgressPercent((int) Math.min(100L,
                                    (existing.getProgressMs() * 100L) / existing.getDurationMs()));
                        }
                        existing.setUpdatedAt(System.currentTimeMillis());
                        database.watchHistoryDao().insert(existing);
                    }
                }
            });
            marker.edit().putBoolean(KEY_LEGACY_MIGRATION_V1, true).apply();
            Log.i(TAG, "Legacy user data migrated to Room: favorites=" + favorites.size()
                    + ", history=" + history.size() + ", continue=" + continueWatching.size());
        } catch (Exception e) {
            // Do not mark completion: the next launch can safely retry the import.
            Log.w(TAG, "Legacy migration will retry: " + e.getMessage());
        }
    }

    private List<FavoriteAnimeEntity> readLegacyFavorites() {
        List<FavoriteAnimeEntity> result = new ArrayList<>();
        String raw = context.getSharedPreferences("anime_favorites", Context.MODE_PRIVATE)
                .getString("favorites_list", "[]");
        try {
            JSONObject wrapper = new JSONObject(raw);
            if (wrapper.has("data")) raw = wrapper.getJSONArray("data").toString();
        } catch (Exception ignored) { }
        try {
            JSONArray items = new JSONArray(raw);
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                String url = WatchedManager.cleanUrl(item.optString("detailUrl", ""));
                if (!isValidUrl(url)) continue;
                result.add(new FavoriteAnimeEntity(normalizeUrlToId(url), item.optString("titulo", ""),
                        item.optString("imagenUrl", ""), url, item.optString("episodio", ""),
                        item.optString("sinopsis", "")));
            }
        } catch (Exception e) { Log.w(TAG, "Invalid legacy favorites ignored"); }
        return result;
    }

    private List<WatchHistoryEntity> readLegacyHistory() {
        List<WatchHistoryEntity> result = new ArrayList<>();
        String raw = context.getSharedPreferences("watched_history", Context.MODE_PRIVATE)
                .getString("watched_history_json", "[]");
        try {
            JSONObject wrapper = new JSONObject(raw);
            if (wrapper.has("data")) raw = wrapper.getJSONArray("data").toString();
        } catch (Exception ignored) { }
        try {
            JSONArray items = new JSONArray(raw);
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                String episodeUrl = WatchedManager.cleanUrl(item.optString("detailUrl", ""));
                String animeUrl = WatchedManager.getAnimeBaseUrl(episodeUrl);
                if (!isValidUrl(episodeUrl) || !isValidUrl(animeUrl)) continue;
                WatchHistoryEntity entry = new WatchHistoryEntity(normalizeUrlToId(animeUrl),
                        item.optString("titulo", ""), item.optString("imagenUrl", ""), animeUrl,
                        item.optString("fuente", ""));
                entry.setLastEpisodeUrl(episodeUrl);
                entry.setEpisodeNumber(WatchedManager.extractEpisodeNumber(episodeUrl));
                entry.setLastEpisodeNumber(entry.getEpisodeNumber());
                entry.setProgressMs(Math.max(0L, item.optLong("progressMs", 0L)));
                long watchedAt = item.optLong("watchedAt", System.currentTimeMillis());
                entry.setWatchedAt(watchedAt);
                entry.setUpdatedAt(watchedAt);
                result.add(entry);
            }
        } catch (Exception e) { Log.w(TAG, "Invalid legacy history ignored"); }
        return result;
    }

    private List<ContinueWatchingEntity> readLegacyContinueWatching() {
        List<ContinueWatchingEntity> result = new ArrayList<>();
        SharedPreferences historyPrefs = context.getSharedPreferences("watch_history", Context.MODE_PRIVATE);
        SharedPreferences progressPrefs = context.getSharedPreferences("video_progress", Context.MODE_PRIVATE);
        String raw = historyPrefs.getString("history_urls", "");
        if (raw == null || raw.trim().isEmpty()) return result;
        for (String encoded : raw.split("\\|\\|")) {
            String[] parts = encoded.split("\\|", 4);
            if (parts.length < 4) continue;
            String urlWithSource = parts[3];
            int sourceSeparator = urlWithSource.indexOf("@@");
            String episodeUrl = WatchedManager.cleanUrl(sourceSeparator >= 0
                    ? urlWithSource.substring(0, sourceSeparator) : urlWithSource);
            String animeUrl = WatchedManager.getAnimeBaseUrl(episodeUrl);
            if (!isValidUrl(episodeUrl) || !isValidUrl(animeUrl)) continue;
            ContinueWatchingEntity entry = new ContinueWatchingEntity(normalizeUrlToId(animeUrl),
                    parts[0], parts[2], animeUrl, sourceSeparator >= 0 ? urlWithSource.substring(sourceSeparator + 2) : "");
            entry.setEpisodeUrl(episodeUrl);
            entry.setEpisodeNumber(WatchedManager.extractEpisodeNumber(episodeUrl));
            entry.setProgressMs(readLegacyProgress(progressPrefs, episodeUrl));
            entry.setDurationMs(progressPrefs.getLong("duration_ms_" + episodeUrl, 0L));
            entry.setLastWatchedAt(System.currentTimeMillis());
            entry.setUpdatedAt(entry.getLastWatchedAt());
            result.add(entry);
        }
        return result;
    }

    private static long readLegacyProgress(SharedPreferences prefs, String episodeUrl) {
        long progress = prefs.getLong("progress_ms_" + episodeUrl, 0L);
        if (progress > 0L) return progress;
        float seconds = prefs.getFloat("progress_sec_" + episodeUrl, 0f);
        return seconds > 0f ? (long) (seconds * 1000f) : 0L;
    }

    /** Imports the two old per-episode formats without overwriting newer Room data. */
    private Map<String, long[]> readLegacyStandaloneProgress() {
        Map<String, long[]> result = new ConcurrentHashMap<>();
        readProgressPairs(context.getSharedPreferences("episode_progress", Context.MODE_PRIVATE), result, false);
        readProgressPairs(context.getSharedPreferences("episode_position", Context.MODE_PRIVATE), result, true);
        return result;
    }

    private static void readProgressPairs(SharedPreferences prefs, Map<String, long[]> output,
                                          boolean positionFormat) {
        for (Map.Entry<String, ?> pair : prefs.getAll().entrySet()) {
            String url = WatchedManager.cleanUrl(pair.getKey());
            if (!isValidUrl(url) || !(pair.getValue() instanceof String)) continue;
            try {
                String[] parts = ((String) pair.getValue()).split(positionFormat ? ":" : ",");
                if (parts.length < 2) continue;
                long progress = Math.max(0L, Long.parseLong(parts[0]));
                long duration = Math.max(0L, Long.parseLong(parts[1]));
                if (duration <= 0L) continue;
                long[] old = output.get(url);
                if (old == null || progress > old[0]) output.put(url, new long[]{progress, duration});
            } catch (Exception ignored) { }
        }
    }

    private static boolean isValidUrl(String value) {
        return value != null && (value.startsWith("https://") || value.startsWith("http://"));
    }

    // ============================================================
    // FAVORITOS
    // ============================================================

    private void registerFavoriteKeys(FavoriteAnimeEntity fav) {
        if (fav == null) return;
        if (fav.getAnimeId() != null && !fav.getAnimeId().trim().isEmpty()) {
            String id = fav.getAnimeId().trim().toLowerCase(java.util.Locale.ROOT);
            favoriteCache.put(fav.getAnimeId(), true);
            favoriteCanonicalKeys.add(id);
        }
        String url = fav.getDetailUrl();
        String title = fav.getTitulo();
        if (url != null && !url.trim().isEmpty()) {
            String normUrl = WatchedManager.normalize(url);
            if (!normUrl.isEmpty()) {
                favoriteCanonicalKeys.add(normUrl.toLowerCase(java.util.Locale.ROOT));
                favoriteCanonicalKeys.add(FirestoreService.normalizeUrlToId(normUrl));
            }
            String slug = com.example.anime.utils.CanonicalAnimeUtil.extractSlugFromUrl(url);
            if (!slug.isEmpty()) {
                favoriteCanonicalKeys.add(slug.toLowerCase(java.util.Locale.ROOT));
                favoriteCanonicalKeys.add("canon_" + slug.toLowerCase(java.util.Locale.ROOT).replace("-", "_"));
            }
        }
        if (title != null && !title.trim().isEmpty()) {
            String canonId = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(title, url);
            if (!canonId.isEmpty()) {
                favoriteCanonicalKeys.add(canonId.toLowerCase(java.util.Locale.ROOT));
            }
            String cleanTitle = com.example.anime.utils.CanonicalAnimeUtil.normalizeAnimeTitle(title)
                    .toLowerCase(java.util.Locale.ROOT);
            if (!cleanTitle.isEmpty()) {
                favoriteCanonicalKeys.add(cleanTitle);
            }
        }
    }

    public void addFavorite(FavoriteAnimeEntity entity) {
        if (entity != null) {
            registerFavoriteKeys(entity);
        }
        if (isMainThread()) {
            executeAsync(() -> addFavorite(entity));
            return;
        }
        entity.setUpdatedAt(System.currentTimeMillis());
        entity.setVersion(entity.getVersion() + 1);
        database.favoriteAnimeDao().insert(entity);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_FAVORITE, SyncOperation.ACTION_SET,
                entity.getAnimeId(), null, 0));
    }

    public void removeFavorite(String animeId) {
        if (animeId != null) {
            favoriteCache.remove(animeId);
            favoriteCanonicalKeys.remove(animeId.toLowerCase(java.util.Locale.ROOT));
        }
        if (isMainThread()) {
            executeAsync(() -> removeFavorite(animeId));
            return;
        }
        database.favoriteAnimeDao().deleteById(animeId);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_FAVORITE, SyncOperation.ACTION_DELETE,
                animeId, null, 0));
        refreshMemoryCacheSync();
    }

    public void removeFavoriteCanonical(String title, String url) {
        if (isMainThread()) {
            executeAsync(() -> removeFavoriteCanonical(title, url));
            return;
        }
        try {
            List<FavoriteAnimeEntity> all = database.favoriteAnimeDao().getAll();
            for (FavoriteAnimeEntity f : all) {
                if (f != null && com.example.anime.utils.CanonicalAnimeUtil.isSameAnime(
                        f.getTitulo(), f.getDetailUrl(), title, url)) {
                    database.favoriteAnimeDao().deleteById(f.getAnimeId());
                    getSyncEngine().enqueueOperation(new SyncOperation(
                            SyncOperation.TYPE_FAVORITE, SyncOperation.ACTION_DELETE,
                            f.getAnimeId(), null, 0));
                }
            }
            refreshMemoryCacheSync();
        } catch (Exception e) {
            Log.w(TAG, "Error removing favorite canonical: " + e.getMessage());
        }
    }

    public boolean isFavorite(String animeId) {
        if (animeId == null || animeId.trim().isEmpty()) return false;
        String cleanId = animeId.trim().toLowerCase(java.util.Locale.ROOT);
        if (favoriteCanonicalKeys.contains(cleanId)) return true;
        Boolean cached = favoriteCache.get(animeId);
        if (cached != null) return cached;
        if (isMainThread()) return false;
        boolean exists = database.favoriteAnimeDao().exists(animeId);
        if (exists) {
            favoriteCache.put(animeId, true);
            favoriteCanonicalKeys.add(cleanId);
        }
        return exists;
    }

    public boolean isFavoriteCanonical(String title, String url) {
        if ((title == null || title.trim().isEmpty()) && (url == null || url.trim().isEmpty())) return false;
        
        // 1. Consulta en RAM L1 (0ms sin bloquear UI)
        if (url != null && !url.trim().isEmpty()) {
            String normUrl = WatchedManager.normalize(url).toLowerCase(java.util.Locale.ROOT);
            if (favoriteCanonicalKeys.contains(normUrl)) return true;
            String urlId = FirestoreService.normalizeUrlToId(url);
            if (favoriteCanonicalKeys.contains(urlId)) return true;
            String slug = com.example.anime.utils.CanonicalAnimeUtil.extractSlugFromUrl(url);
            if (!slug.isEmpty()) {
                if (favoriteCanonicalKeys.contains(slug.toLowerCase(java.util.Locale.ROOT))) return true;
                if (favoriteCanonicalKeys.contains("canon_" + slug.toLowerCase(java.util.Locale.ROOT).replace("-", "_"))) return true;
            }
        }
        if (title != null && !title.trim().isEmpty()) {
            String canonId = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(title, url);
            if (!canonId.isEmpty() && favoriteCanonicalKeys.contains(canonId.toLowerCase(java.util.Locale.ROOT))) return true;
            String cleanTitle = com.example.anime.utils.CanonicalAnimeUtil.normalizeAnimeTitle(title)
                    .toLowerCase(java.util.Locale.ROOT);
            if (favoriteCanonicalKeys.contains(cleanTitle)) return true;
        }
        return false;
    }

    public List<FavoriteAnimeEntity> getFavorites() {
        if (isMainThread()) return new ArrayList<>();
        return database.favoriteAnimeDao().getAll();
    }

    public void replaceAllFavorites(List<FavoriteAnimeEntity> entities) {
        if (isMainThread()) {
            executeAsync(() -> replaceAllFavorites(entities));
            return;
        }
        database.runInTransaction(() -> {
            database.favoriteAnimeDao().deleteAll();
            database.favoriteAnimeDao().insertAll(entities);
        });
        refreshMemoryCacheSync();
    }

    // ============================================================
    // HISTORIAL DE REPRODUCCIÓN (WatchHistory + Progress)
    // ============================================================

    /**
     * Guarda o actualiza el progreso de un anime.
     * UNIFICA: ProgressManager.saveProgress(), PositionRestorer.savePosition(),
     * WatchedHistoryManager.addWatchedEpisode()
     */
    public void saveProgress(WatchHistoryEntity entity) {
        saveProgress(entity, false);
    }

    public void saveProgress(WatchHistoryEntity entity, boolean forceCloudSync) {
        if (isMainThread()) {
            executeAsync(() -> saveProgress(entity, forceCloudSync));
            return;
        }
        long now = System.currentTimeMillis();
        entity.setUpdatedAt(now);
        com.example.anime.tracking.WatchTrackingRepository.get(context).playback(entity.getTitulo(), entity.getImagenUrl(), entity.getLastEpisodeUrl(), entity.getFuente(), entity.getProgressMs(), false, entity.getWatchedAt());

        // Limpiar cualquier entrada duplicada del mismo anime con ID diferente (ej. legacy vs canónico o JKAnime vs AV1)
        try {
            List<WatchHistoryEntity> allHistory = database.watchHistoryDao().getAll();
            if (allHistory != null) {
                for (WatchHistoryEntity h : allHistory) {
                    if (h != null && !h.getAnimeId().equals(entity.getAnimeId())) {
                        if (com.example.anime.utils.CanonicalAnimeUtil.isSameTrackedAnime(
                                h.getTitulo(), h.getDetailUrl(), entity.getTitulo(), entity.getDetailUrl())) {
                            copyCompletion(entity, com.example.anime.data.sync.ConflictResolver.completionDecision(entity, h));
                            if (h.getEpisodeNumber() > entity.getEpisodeNumber()) {
                                entity.setEpisodeNumber(h.getEpisodeNumber());
                                entity.setLastEpisodeNumber(h.getLastEpisodeNumber());
                                entity.setLastEpisodeUrl(h.getLastEpisodeUrl());
                                entity.setProgressMs(h.getProgressMs());
                                entity.setDurationMs(h.getDurationMs());
                                entity.setProgressPercent(h.getProgressPercent());
                            }
                            database.watchHistoryDao().deleteById(h.getAnimeId());
                            clearHistorySyncState(h.getAnimeId());
                            getSyncEngine().enqueueOperation(new SyncOperation(
                                    SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_DELETE,
                                    h.getAnimeId(), null, 0));
                            Log.d(TAG, "Eliminado registro duplicado previo en Room/Sync para mismo anime en watch_history: " + h.getAnimeId());
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error cleaning duplicate watch history: " + e.getMessage());
        }

        WatchHistoryEntity existing = database.watchHistoryDao().getById(entity.getAnimeId());
        if (existing != null) {
            copyCompletion(entity, com.example.anime.data.sync.ConflictResolver.completionDecision(entity, existing));
            if (existing.getEpisodeNumber() > entity.getEpisodeNumber()) {
                entity.setEpisodeNumber(existing.getEpisodeNumber());
                entity.setLastEpisodeNumber(existing.getLastEpisodeNumber());
                entity.setLastEpisodeUrl(existing.getLastEpisodeUrl());
                entity.setDetailUrl(existing.getDetailUrl());
                entity.setFuente(existing.getFuente());
                entity.setProgressMs(existing.getProgressMs());
                entity.setDurationMs(existing.getDurationMs());
                entity.setProgressPercent(existing.getProgressPercent());
            } else if (existing.getEpisodeNumber() == entity.getEpisodeNumber()) {
                if (entity.getDurationMs() <= 0L) {
                    entity.setDurationMs(existing.getDurationMs());
                } else {
                    entity.setDurationMs(Math.max(existing.getDurationMs(), entity.getDurationMs()));
                }

                if (entity.getProgressPercent() <= 0) {
                    if (entity.getDurationMs() > 0L) {
                        entity.setProgressPercent((int) Math.min(100L,
                                (entity.getProgressMs() * 100L) / entity.getDurationMs()));
                    } else {
                        entity.setProgressPercent(existing.getProgressPercent());
                    }
                }
            }
            entity.setVersion(existing.getVersion() + 1);
            database.watchHistoryDao().update(entity);
        } else {
            entity.setVersion(1);
            database.watchHistoryDao().insert(entity);
        }
        if (forceCloudSync || shouldEnqueueHistorySync(entity, existing, now)) {
            getSyncEngine().enqueueOperation(new SyncOperation(
                    SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET,
                    entity.getAnimeId(), null, 0));
            rememberHistorySyncState(entity, now);
        }
    }

    /**
     * Obtiene el progreso guardado de un anime.
     */
    public WatchHistoryEntity getProgress(String animeId) {
        if (isMainThread()) return null;
        return database.watchHistoryDao().getById(animeId);
    }

    /**
     * Obtiene progreso en milisegundos de un anime (para reanudar reproducción).
     */
    public long getProgressMs(String animeId) {
        if (isMainThread()) return 0L;
        WatchHistoryEntity entry = database.watchHistoryDao().getById(animeId);
        return entry != null ? entry.getProgressMs() : 0L;
    }

    /**
     * Compatibility entry point for old per-episode progress callers. Room keeps the
     * canonical progress in the current history/continue-watching record for its anime.
     */
    public void saveEpisodeProgress(String episodeUrl, long progressMs, long durationMs) {
        String cleanEpisodeUrl = WatchedManager.cleanUrl(episodeUrl);
        if (!cleanEpisodeUrl.isEmpty()) {
            episodeProgressCache.put(cleanEpisodeUrl, Math.max(0L, progressMs));
            episodeDurationCache.put(cleanEpisodeUrl, Math.max(0L, durationMs));
        }
        if (isMainThread()) {
            executeAsync(() -> saveEpisodeProgress(episodeUrl, progressMs, durationMs));
            return;
        }
        String animeUrl = WatchedManager.getAnimeBaseUrl(cleanEpisodeUrl);
        if (!isValidUrl(cleanEpisodeUrl) || !isValidUrl(animeUrl)) return;
        String animeId = normalizeUrlToId(animeUrl);
        long safeProgress = Math.max(0L, progressMs);
        long safeDuration = Math.max(0L, durationMs);
        long now = System.currentTimeMillis();
        database.runInTransaction(() -> {
            WatchHistoryEntity history = database.watchHistoryDao().getById(animeId);
            if (history == null) {
                history = new WatchHistoryEntity(animeId, "", "", animeUrl, "");
                database.watchHistoryDao().insert(history);
            }
            history.setLastEpisodeUrl(cleanEpisodeUrl);
            history.setEpisodeNumber(WatchedManager.extractEpisodeNumber(cleanEpisodeUrl));
            history.setLastEpisodeNumber(history.getEpisodeNumber());
            history.setProgressMs(safeProgress);
            history.setDurationMs(safeDuration);
            history.setProgressPercent(safeDuration > 0L
                    ? (int) Math.min(100L, (safeProgress * 100L) / safeDuration) : 0);
            history.setWatchedAt(now);
            history.setUpdatedAt(now);
            database.watchHistoryDao().insert(history);

            ContinueWatchingEntity current = database.continueWatchingDao().getById(animeId);
            if (current != null && cleanEpisodeUrl.equals(WatchedManager.cleanUrl(current.getEpisodeUrl()))) {
                current.setProgressMs(safeProgress);
                current.setDurationMs(safeDuration);
                current.setProgressPercent(history.getProgressPercent());
                current.setLastWatchedAt(now);
                current.setUpdatedAt(now);
                database.continueWatchingDao().update(current);
            }
        });
    }

    public long getEpisodeProgressMs(String episodeUrl) {
        if (episodeUrl == null) return 0L;
        String cleanEpisodeUrl = WatchedManager.cleanUrl(episodeUrl);
        if (cleanEpisodeUrl.isEmpty()) return 0L;
        Long cached = episodeProgressCache.get(cleanEpisodeUrl);
        if (cached != null && cached > 0L) return cached;
        if (isMainThread()) return cached != null ? cached : 0L;
        String animeUrl = WatchedManager.getAnimeBaseUrl(cleanEpisodeUrl);
        if (!isValidUrl(cleanEpisodeUrl) || !isValidUrl(animeUrl)) return 0L;
        String animeId = normalizeUrlToId(animeUrl);
        ContinueWatchingEntity current = database.continueWatchingDao().getById(animeId);
        if (current != null && cleanEpisodeUrl.equals(WatchedManager.cleanUrl(current.getEpisodeUrl()))) {
            episodeProgressCache.put(cleanEpisodeUrl, current.getProgressMs());
            return current.getProgressMs();
        }
        WatchHistoryEntity history = database.watchHistoryDao().getById(animeId);
        if (history != null && cleanEpisodeUrl.equals(WatchedManager.cleanUrl(history.getLastEpisodeUrl()))) {
            episodeProgressCache.put(cleanEpisodeUrl, history.getProgressMs());
            return history.getProgressMs();
        }
        return 0L;
    }

    public long getEpisodeDurationMs(String episodeUrl) {
        if (episodeUrl == null) return 0L;
        String cleanEpisodeUrl = WatchedManager.cleanUrl(episodeUrl);
        if (cleanEpisodeUrl.isEmpty()) return 0L;
        Long cached = episodeDurationCache.get(cleanEpisodeUrl);
        if (cached != null && cached > 0L) return cached;
        if (isMainThread()) return cached != null ? cached : 0L;
        String animeUrl = WatchedManager.getAnimeBaseUrl(cleanEpisodeUrl);
        if (!isValidUrl(cleanEpisodeUrl) || !isValidUrl(animeUrl)) return 0L;
        String animeId = normalizeUrlToId(animeUrl);
        ContinueWatchingEntity current = database.continueWatchingDao().getById(animeId);
        if (current != null && cleanEpisodeUrl.equals(WatchedManager.cleanUrl(current.getEpisodeUrl()))) {
            episodeDurationCache.put(cleanEpisodeUrl, current.getDurationMs());
            return current.getDurationMs();
        }
        WatchHistoryEntity history = database.watchHistoryDao().getById(animeId);
        if (history != null && cleanEpisodeUrl.equals(WatchedManager.cleanUrl(history.getLastEpisodeUrl()))) {
            episodeDurationCache.put(cleanEpisodeUrl, history.getDurationMs());
            return history.getDurationMs();
        }
        return 0L;
    }

    public int getEpisodeProgressPercent(String episodeUrl) {
        if (isMainThread()) return -1;
        String cleanEpisodeUrl = WatchedManager.cleanUrl(episodeUrl);
        String animeUrl = WatchedManager.getAnimeBaseUrl(cleanEpisodeUrl);
        if (!isValidUrl(cleanEpisodeUrl) || !isValidUrl(animeUrl)) return -1;
        String animeId = normalizeUrlToId(animeUrl);
        ContinueWatchingEntity current = database.continueWatchingDao().getById(animeId);
        if (current != null && cleanEpisodeUrl.equals(WatchedManager.cleanUrl(current.getEpisodeUrl()))
                && current.getDurationMs() > 0L) return current.getProgressPercent();
        WatchHistoryEntity history = database.watchHistoryDao().getById(animeId);
        if (history != null && cleanEpisodeUrl.equals(WatchedManager.cleanUrl(history.getLastEpisodeUrl()))
                && history.getDurationMs() > 0L) return history.getProgressPercent();
        return -1;
    }

    public void clearEpisodeProgress(String episodeUrl) {
        if (isMainThread()) {
            executeAsync(() -> clearEpisodeProgress(episodeUrl));
            return;
        }
        saveEpisodeProgress(episodeUrl, 0L, 0L);
    }

    public LiveData<List<WatchHistoryEntity>> getWatchHistoryLive() { return database.watchHistoryDao().getAllLive(); }

    public LiveData<List<EpisodeHistoryEntity>> getEpisodeHistoryLive() {
        return database.episodeHistoryDao().getAllLive();
    }

    public List<EpisodeHistoryEntity> getEpisodeHistory() {
        return database.episodeHistoryDao().getAll();
    }

    /** Saves a visit immediately to Room; the existing history sync queue uploads it later. */
    public void recordEpisodeHistory(AnimeItem item, boolean watched) {
        if (item == null) return;
        String url = WatchedManager.cleanUrl(item.getDetailUrl());
        if (url.isEmpty() || (WatchedManager.extractEpisodeNumber(url) <= 0
                && (item.getEpisodio() == null || item.getEpisodio().trim().isEmpty()))) return;
        if (isMainThread()) {
            executeAsync(() -> recordEpisodeHistory(item, watched));
            return;
        }
        String baseUrl = WatchedManager.getAnimeBaseUrl(url);
        String animeId = com.example.anime.tracking.WatchTrackingRepository.get(context)
                .identity(item.getTitulo(), url);
        if (animeId == null || animeId.isEmpty()) animeId = normalizeUrlToId(baseUrl);
        if (animeId == null || animeId.isEmpty()) return;
        long now = System.currentTimeMillis();
        EpisodeHistoryEntity entry = database.episodeHistoryDao().getByUrl(url);
        if (entry == null) {
            entry = new EpisodeHistoryEntity();
            entry.episodeUrl = url;
            entry.animeId = animeId;
            entry.visibilityUpdatedAt = now;
        }
        entry.animeId = animeId;
        if (item.getTitulo() != null && !item.getTitulo().trim().isEmpty()) entry.animeTitle = item.getTitulo().trim();
        if (item.getEpisodio() != null && !item.getEpisodio().trim().isEmpty()) entry.episodeLabel = item.getEpisodio().trim();
        if (item.getFuente() != null && !item.getFuente().trim().isEmpty()) entry.source = item.getFuente().trim();
        String preview = EpisodeImageUrls.normalize(item.getEpisodeThumbnailUrl(), url);
        String poster = EpisodeImageUrls.normalize(item.getAnimePosterUrl(), url);
        if (poster.isEmpty() && !preview.equals(item.getImagenUrl())) {
            poster = EpisodeImageUrls.normalize(item.getImagenUrl(), url);
        }
        if (!preview.isEmpty() && !preview.equals(entry.thumbnailUrl)) {
            entry.thumbnailUrl = preview;
            entry.imageUpdatedAt = now;
            entry.thumbnailUpdatedAt = now;
        }
        if (!poster.isEmpty() && !poster.equals(entry.posterUrl)) {
            entry.posterUrl = poster;
            entry.imageUpdatedAt = now;
            entry.posterUpdatedAt = now;
        }
        if (item.getReplayStartedAt() <= 0L && item.getProgressMs() > 0 && item.getProgressMs() != entry.progressMs) {
            entry.progressMs = item.getProgressMs();
            entry.positionUpdatedAt = now;
        }
        if (watched && !entry.watched) {
            entry.watched = true;
            entry.watchedUpdatedAt = now;
        }
        if (!entry.visible) {
            entry.visible = true;
            entry.visibilityUpdatedAt = now;
        }
        entry.lastViewedAt = now;
        entry.updatedAt = now;
        database.episodeHistoryDao().insert(entry);
        ensureAnimeHistoryForEpisode(entry, baseUrl);
        String uid = FirestoreService.getInstance().getCurrentUid();
        if (uid != null && (!entry.thumbnailUrl.isEmpty() || !entry.posterUrl.isEmpty())) {
            new com.example.anime.utils.ProfilePosterStore(context, uid).prefetch(context,
                    java.util.Arrays.asList(entry.thumbnailUrl, entry.posterUrl));
        }
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET, animeId, null, 0));
        if (watched && !entry.thumbnailUrl.isEmpty()) {
            enrichWatchedEpisodeImage(url, entry.thumbnailUrl);
        }
    }

    private void ensureAnimeHistoryForEpisode(EpisodeHistoryEntity episode, String baseUrl) {
        WatchHistoryEntity history = database.watchHistoryDao().getById(episode.animeId);
        if (history == null) {
            history = new WatchHistoryEntity(episode.animeId, episode.animeTitle,
                    episode.posterUrl, baseUrl, episode.source);
            history.setLastEpisodeUrl(episode.episodeUrl);
            int number = WatchedManager.extractEpisodeNumber(episode.episodeUrl);
            history.setEpisodeNumber(number);
            history.setLastEpisodeNumber(number);
            history.setWatchedAt(episode.lastViewedAt);
            database.watchHistoryDao().insert(history);
        } else if ((history.getImagenUrl() == null || history.getImagenUrl().isEmpty())
                && !episode.posterUrl.isEmpty()) {
            history.setImagenUrl(episode.posterUrl);
            database.watchHistoryDao().update(history);
        }
    }

    private void enrichWatchedEpisodeImage(String episodeUrl, String previewUrl) {
        WatchedEpisodeEntity watched = database.watchedEpisodeDao().getByUrl(episodeUrl);
        if (watched == null || previewUrl.equals(watched.getImageUrl())) return;
        watched.setImageUrl(previewUrl);
        watched.setUpdatedAt(System.currentTimeMillis());
        watched.setVersion(watched.getVersion() + 1);
        watched.setSynced(false);
        database.watchedEpisodeDao().insert(watched);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_WATCHED, SyncOperation.ACTION_SET, episodeUrl, null, 0));
    }

    public void hideEpisodeHistory(String episodeUrl, String title) {
        String clean = WatchedManager.cleanUrl(episodeUrl);
        if (clean.isEmpty()) return;
        if (isMainThread()) {
            executeAsync(() -> hideEpisodeHistory(clean, title));
            return;
        }
        long now = System.currentTimeMillis();
        EpisodeHistoryEntity entry = database.episodeHistoryDao().getByUrl(clean);
        if (entry == null) {
            entry = new EpisodeHistoryEntity();
            entry.episodeUrl = clean;
            entry.lastViewedAt = now;
            entry.animeTitle = title == null ? "" : title;
            String id = com.example.anime.tracking.WatchTrackingRepository.get(context).identity(title, clean);
            entry.animeId = id != null && !id.isEmpty() ? id
                    : normalizeUrlToId(WatchedManager.getAnimeBaseUrl(clean));
            ensureAnimeHistoryForEpisode(entry, WatchedManager.getAnimeBaseUrl(clean));
        }
        entry.visible = false;
        entry.visibilityUpdatedAt = now;
        entry.watched = false;
        entry.watchedUpdatedAt = now;
        entry.updatedAt = now;
        database.episodeHistoryDao().insert(entry);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET, entry.animeId, null, 0));
    }

    public void updateEpisodeHistoryProgress(String episodeUrl, long progressMs) {
        String clean = WatchedManager.cleanUrl(episodeUrl);
        if (clean.isEmpty() || progressMs < 0) return;
        if (isMainThread()) {
            executeAsync(() -> updateEpisodeHistoryProgress(clean, progressMs));
            return;
        }
        EpisodeHistoryEntity entry = database.episodeHistoryDao().getByUrl(clean);
        if (entry == null || entry.progressMs == progressMs) return;
        long now = System.currentTimeMillis();
        entry.progressMs = progressMs;
        entry.positionUpdatedAt = now;
        entry.updatedAt = now;
        entry.lastViewedAt = now;
        database.episodeHistoryDao().insert(entry);
        if (entry.animeId != null && !entry.animeId.isEmpty()) {
            getSyncEngine().enqueueOperation(new SyncOperation(
                    SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET, entry.animeId, null, 0));
        }
    }

    /** Imports legacy history once per account without replacing richer episode previews. */
    public void migrateLegacyEpisodeHistory(String uid) {
        if (uid == null || uid.isEmpty() || isMainThread()) return;
        String marker = "episode_history_v1_" + uid;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_MIGRATION, Context.MODE_PRIVATE);
        if (prefs.getBoolean(marker, false)) return;
        for (com.example.anime.WatchedHistoryManager.WatchedEntry legacy
                : com.example.anime.WatchedHistoryManager.getWatchedHistory(context)) {
            if (legacy == null || legacy.detailUrl == null) continue;
            String clean = WatchedManager.cleanUrl(legacy.detailUrl);
            if (clean.isEmpty() || database.episodeHistoryDao().getByUrl(clean) != null) continue;
            AnimeItem item = new AnimeItem(legacy.title, legacy.episode,
                    legacy.imageUrl, clean, 0);
            item.setFuente(legacy.fuente);
            item.setAnimePosterUrl(legacy.imageUrl);
            item.setProgressMs(legacy.progressMs);
            recordEpisodeHistory(item, WatchedManager.isWatched(context, clean, legacy.title));
        }
        for (WatchedEpisodeEntity legacy : database.watchedEpisodeDao().getAll()) {
            if (legacy == null || legacy.getEpisodeUrl() == null) continue;
            String clean = WatchedManager.cleanUrl(legacy.getEpisodeUrl());
            if (clean.isEmpty() || database.episodeHistoryDao().getByUrl(clean) != null) continue;
            AnimeItem item = new AnimeItem(legacy.getAnimeTitle(),
                    legacy.getEpisodeNumber() > 0 ? "Episodio " + legacy.getEpisodeNumber() : "Episodio",
                    legacy.getImageUrl(), clean, 0);
            item.setAnimePosterUrl(legacy.getImageUrl());
            item.setFuente(clean.contains("animeav1.com") ? "animeav1" : "jkanime");
            item.setProgressMs(legacy.getProgressMs());
            recordEpisodeHistory(item, true);
        }
        for (WatchHistoryEntity legacy : database.watchHistoryDao().getAll()) {
            if (legacy == null || legacy.getLastEpisodeUrl() == null) continue;
            String clean = WatchedManager.cleanUrl(legacy.getLastEpisodeUrl());
            if (clean.isEmpty() || database.episodeHistoryDao().getByUrl(clean) != null) continue;
            AnimeItem item = new AnimeItem(legacy.getTitulo(),
                    "Episodio " + legacy.getEpisodeNumber(), legacy.getImagenUrl(), clean, 0);
            item.setAnimePosterUrl(legacy.getImagenUrl());
            item.setFuente(legacy.getFuente());
            item.setProgressMs(legacy.getProgressMs());
            recordEpisodeHistory(item, WatchedManager.isWatched(context, clean, legacy.getTitulo()));
        }
        prefs.edit().putBoolean(marker, true).apply();
    }

    public List<WatchHistoryEntity> getWatchHistory() {
        if (isMainThread()) return new ArrayList<>();
        return consolidateWatchHistory(database.watchHistoryDao().getAll());
    }

    public List<WatchHistoryEntity> getInProgressWatchHistory() {
        if (isMainThread()) return new ArrayList<>();
        List<WatchHistoryEntity> history = getWatchHistory();
        history.removeIf(WatchHistoryEntity::isCompleted);
        return history;
    }

    public List<WatchHistoryEntity> getCompletedHistory() {
        if (isMainThread()) return new ArrayList<>();
        List<WatchHistoryEntity> history = getWatchHistory();
        history.removeIf(row -> !row.isCompleted());
        return history;
    }

    public static List<WatchHistoryEntity> consolidateWatchHistory(List<WatchHistoryEntity> rawList) {
        if (rawList == null || rawList.isEmpty()) return new ArrayList<>();
        List<WatchHistoryEntity> consolidated = new ArrayList<>();
        for (WatchHistoryEntity item : rawList) {
            if (item == null) continue;
            boolean duplicateFound = false;
            for (int i = 0; i < consolidated.size(); i++) {
                WatchHistoryEntity existing = consolidated.get(i);
                if (existing != null && com.example.anime.utils.CanonicalAnimeUtil.isSameTrackedAnime(
                        existing.getTitulo(), existing.getDetailUrl(), item.getTitulo(), item.getDetailUrl())) {
                    duplicateFound = true;
                    consolidated.set(i, com.example.anime.data.sync.ConflictResolver
                            .resolveWatchHistory(existing, item).resolved);
                    break;
                }
            }
            if (!duplicateFound) {
                consolidated.add(item);
            }
        }
        return consolidated;
    }

    public void clearWatchHistory() {
        if (isMainThread()) {
            executeAsync(this::clearWatchHistory);
            return;
        }
        database.watchHistoryDao().deleteAll();
    }

    /** Resets playback only. Favorites, profile data, and poster caches are untouched. */
    public void resetPlaybackHistory(ResultCallback<Boolean> onComplete) {
        SyncEngine engine = getSyncEngine();
        final String uid = FirestoreService.getInstance().getCurrentUid();
        engine.beginPlaybackReset();
        executeAsync(() -> {
            boolean success = false;
            try {
                String generation = uid == null ? null : UUID.randomUUID().toString();
                clearPlaybackData(generation, uid);
                success = true;
            } catch (Exception e) {
                Log.e(TAG, "Could not reset playback data", e);
            } finally {
                engine.endPlaybackReset();
                if (onComplete != null) onComplete.onResult(success);
            }
        });
    }

    /** Called when another device has already reset this account's playback. */
    public void clearPlaybackFromCloud() {
        clearPlaybackData(null, FirestoreService.getInstance().getCurrentUid());
    }

    private void clearPlaybackData(String resetGeneration, String uid) {
        database.runInTransaction(() -> {
            database.watchHistoryDao().deleteAll();
            database.watchedEpisodeDao().deleteAll();
            database.episodeHistoryDao().deleteAll();
            database.continueWatchingDao().deleteAll();
            database.watchTrackingDao().clear();
            database.syncQueue().deletePlaybackOperations();
            if (resetGeneration != null) {
                database.syncQueue().deleteByDataTypeAndEntity(
                        SyncOperation.TYPE_PLAYBACK_RESET, uid);
                database.syncQueue().enqueue(new SyncOperation(
                        SyncOperation.TYPE_PLAYBACK_RESET, SyncOperation.ACTION_DELETE,
                        uid, resetGeneration, 100));
            }
        });
        String[] playbackPrefs = {
                "watched_history", "anime_completed", "watch_history",
                "continue_watching_new_episodes",
                "episode_progress", "episode_position", "watch_progress",
                "pending_next_episodes", "PendingWatchedPrefs", "watch_tracking_scheduler"
        };
        for (String name : playbackPrefs) {
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit();
        }
        SharedPreferences videoPrefs = context.getSharedPreferences("video_progress", Context.MODE_PRIVATE);
        String language = videoPrefs.getString("language_preference", null);
        SharedPreferences.Editor videoEditor = videoPrefs.edit().clear();
        if (language != null) videoEditor.putString("language_preference", language);
        videoEditor.commit();
        WatchedManager.clearAllWatched(context);
        if (uid != null) {
            context.getSharedPreferences("sync_engine_delta_prefs", Context.MODE_PRIVATE).edit()
                    .remove("last_login_sync_at_" + uid)
                    .remove("last_history_tracking_v2_" + uid)
                    .remove("last_history_images_v3_" + uid)
                    .remove("last_watched_sync_" + uid)
                    .remove("last_cw_tracking_v2_" + uid)
                    .commit();
        }
        context.getSharedPreferences(PREFS_MIGRATION, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_LEGACY_MIGRATION_V1, true).commit();
        com.example.anime.tracking.WatchTrackingRepository.get(context).reload();
        continueWatchingCache.clear();
        episodeProgressCache.clear();
        episodeDurationCache.clear();
        watchedEpisodeCache.clear();
        lastContinueSyncAtMs.clear();
        lastContinueSyncProgressMs.clear();
        lastContinueSyncEpisode.clear();
        lastHistorySyncAtMs.clear();
        lastHistorySyncProgressMs.clear();
        lastHistorySyncEpisode.clear();
        Log.i(TAG, "Playback data reset; favorites retained");
    }

    // ============================================================
    // CONTINUAR VIENDO
    // ============================================================

    public void saveContinueWatching(ContinueWatchingEntity entity) {
        saveContinueWatching(entity, false);
    }

    public void saveContinueWatching(ContinueWatchingEntity entity, boolean forceCloudSync) {
        if (entity == null) return;
        String cleanEpisodeUrl = WatchedManager.cleanUrl(entity.getEpisodeUrl());
        if (cleanEpisodeUrl.isEmpty()) {
            cleanEpisodeUrl = WatchedManager.cleanUrl(entity.getDetailUrl());
            if (!cleanEpisodeUrl.isEmpty()) entity.setEpisodeUrl(cleanEpisodeUrl);
        }
        // Reject a late save before it can overwrite the cached successor.
        if (!cleanEpisodeUrl.isEmpty()
                && entity.getReplayStartedAt() <= 0L
                && (WatchedManager.isWatched(context, cleanEpisodeUrl) || isEpisodeWatched(cleanEpisodeUrl))) {
            ContinueWatchingEntity current = getContinueWatchingEntry(entity.getAnimeId());
            if (current == null || current.getReplayStartedAt() <= 0L) {
                removeContinueWatchingForEpisode(entity.getAnimeId(), cleanEpisodeUrl);
            }
            Log.d(TAG, "Skip ContinueWatching save for watched episode: " + cleanEpisodeUrl);
            return;
        }
        ContinueWatchingEntity current = getContinueWatchingEntry(entity.getAnimeId());
        if (current != null && current.getReplayStartedAt() > 0L
                && (entity.getLastWatchedAt() < current.getReplayStartedAt()
                    || (entity.getReplayStartedAt() <= 0L && entity.getProgressMs() <= 0L))) return;
        if (entity.getAnimeId() != null) {
            continueWatchingCache.put(entity.getAnimeId(), entity);
            String ep = entity.getEpisodeUrl();
            if (ep == null || ep.isEmpty()) ep = entity.getDetailUrl();
            if (ep != null) {
                String clean = WatchedManager.cleanUrl(ep);
                if (!clean.isEmpty()) {
                    episodeProgressCache.put(clean, entity.getProgressMs());
                    episodeDurationCache.put(clean, entity.getDurationMs());
                }
            }
        }
        if (isMainThread()) {
            executeAsync(() -> saveContinueWatching(entity, forceCloudSync));
            return;
        }
        long now = System.currentTimeMillis();
        entity.setUpdatedAt(now);

        // Limpiar cualquier entrada duplicada del mismo anime con ID diferente (ej. legacy vs canónico o JKAnime vs AV1)
        try {
            List<ContinueWatchingEntity> allCW = database.continueWatchingDao().getAll();
            if (allCW != null) {
                for (ContinueWatchingEntity cw : allCW) {
                    if (cw != null && !cw.getAnimeId().equals(entity.getAnimeId())) {
                        if (com.example.anime.utils.CanonicalAnimeUtil.isSameTrackedAnime(cw.getTitulo(), cw.getDetailUrl(), entity.getTitulo(), entity.getDetailUrl())) {
                            database.continueWatchingDao().deleteById(cw.getAnimeId());
                            clearContinueSyncState(cw.getAnimeId());
                            continueWatchingCache.remove(cw.getAnimeId());
                            getSyncEngine().enqueueOperation(new SyncOperation(
                                    SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_DELETE,
                                    cw.getAnimeId(), null, 0));
                            Log.d(TAG, "Eliminado registro duplicado previo en Room/Sync para mismo anime: " + cw.getAnimeId());
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error cleaning duplicate continue watching: " + e.getMessage());
        }

        entity.setHasNewEpisode(com.example.anime.tracking.WatchTrackingRepository.get(context).isNew(entity.getTitulo(), cleanEpisodeUrl, entity.getProgressMs()));
        ContinueWatchingEntity existing = database.continueWatchingDao().getById(entity.getAnimeId());
        WatchHistoryEntity history = database.watchHistoryDao().getById(entity.getAnimeId());
        if (history != null && history.isCompleted() && entity.getReplayStartedAt() <= 0L
                && !WatchedManager.isWatched(context, cleanEpisodeUrl, entity.getTitulo())) {
            history.setCompleted(false);
            history.setCompletedAt(0L);
            history.setCompletionEvidenceJson(null);
            history.setCompletionUpdatedAt(Math.max(System.currentTimeMillis(), history.getCompletionUpdatedAt() + 1));
            history.setVersion(history.getVersion() + 1);
            history.setUpdatedAt(System.currentTimeMillis());
            database.watchHistoryDao().update(history);
            getSyncEngine().enqueueOperation(new SyncOperation(
                    SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET,
                    entity.getAnimeId(), null, 0));
            com.example.anime.CompletedManager.removeCompleted(context, entity.getDetailUrl(), entity.getTitulo());
        }
        if (existing != null) {
            if (entity.getLastWatchedAt() <= 0L) {
                entity.setLastWatchedAt(existing.getLastWatchedAt() > 0L ? existing.getLastWatchedAt() : now);
            }
            if (existing.getEpisodeNumber() == entity.getEpisodeNumber()) {
                if (entity.getNewEpisodeDetectedAt() <= 0L) {
                    entity.setNewEpisodeDetectedAt(existing.getNewEpisodeDetectedAt());
                }
                if (entity.getDurationMs() <= 0L) {
                    entity.setDurationMs(existing.getDurationMs());
                } else {
                    entity.setDurationMs(Math.max(existing.getDurationMs(), entity.getDurationMs()));
                }

                if (entity.getProgressPercent() <= 0) {
                    if (entity.getDurationMs() > 0L) {
                        entity.setProgressPercent((int) Math.min(100L,
                                (entity.getProgressMs() * 100L) / entity.getDurationMs()));
                    } else {
                        entity.setProgressPercent(existing.getProgressPercent());
                    }
                }
            } else if (entity.getEpisodeNumber() > existing.getEpisodeNumber()) {
                // El usuario avanzó a un episodio posterior: mantener datos del nuevo episodio
                if (entity.getDurationMs() <= 0L && existing.getDurationMs() > 0L) {
                    entity.setDurationMs(existing.getDurationMs());
                }
                if (entity.getLastWatchedAt() <= existing.getLastWatchedAt()) {
                    entity.setLastWatchedAt(now);
                }
            }
            entity.setHasNewEpisode(com.example.anime.tracking.WatchTrackingRepository.get(context).isNew(entity.getTitulo(), cleanEpisodeUrl, entity.getProgressMs()));
            // Preservar broadcastDay y lastWeeklyEpisodeDetectedAt
            if ((entity.getBroadcastDay() == null || entity.getBroadcastDay().isEmpty()) && existing.getBroadcastDay() != null) {
                entity.setBroadcastDay(existing.getBroadcastDay());
            }
            if (entity.getLastWeeklyEpisodeDetectedAt() <= 0L && existing.getLastWeeklyEpisodeDetectedAt() > 0L) {
                entity.setLastWeeklyEpisodeDetectedAt(existing.getLastWeeklyEpisodeDetectedAt());
            }
            entity.setVersion(existing.getVersion() + 1);
            database.continueWatchingDao().update(entity);
        } else {
            if (entity.getLastWatchedAt() <= 0L) {
                entity.setLastWatchedAt(now);
            }
            entity.setVersion(1);
            database.continueWatchingDao().insert(entity);
        }

        if (forceCloudSync || shouldEnqueueContinueSync(entity, existing, now)) {
            getSyncEngine().enqueueOperation(new SyncOperation(
                    SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_SET,
                    entity.getAnimeId(), null, 0));
            rememberContinueSyncState(entity, now);
        }
    }

    public void updateContinueWatchingBroadcastDay(String animeId, String day) {
        if (animeId == null || day == null) return;
        executeAsync(() -> {
            try {
                database.continueWatchingDao().updateBroadcastDay(animeId, day);
                ContinueWatchingEntity cached = continueWatchingCache.get(animeId);
                if (cached != null) {
                    cached.setBroadcastDay(day);
                }
            } catch (Exception e) {
                Log.w(TAG, "Error updating broadcastDay in Room: " + e.getMessage());
            }
        });
    }

    public void updateContinueWatchingLastWeeklyEpisode(String animeId, long timestamp) {
        if (animeId == null) return;
        executeAsync(() -> {
            try {
                database.continueWatchingDao().updateLastWeeklyEpisodeDetectedAt(animeId, timestamp);
                ContinueWatchingEntity cached = continueWatchingCache.get(animeId);
                if (cached != null) {
                    cached.setLastWeeklyEpisodeDetectedAt(timestamp);
                }
            } catch (Exception e) {
                Log.w(TAG, "Error updating lastWeeklyEpisodeDetectedAt in Room: " + e.getMessage());
            }
        });
    }

    /** Remove only the outgoing episode; a validated successor belongs to the same anime ID. */
    public void removeContinueWatchingForEpisode(String animeId, String episodeUrl) {
        if (animeId == null || animeId.trim().isEmpty()
                || WatchedManager.cleanUrl(episodeUrl).isEmpty()) return;
        if (isMainThread()) {
            executeAsync(() -> removeContinueWatchingForEpisode(animeId, episodeUrl));
            return;
        }
        database.runInTransaction(() -> {
            ContinueWatchingEntity current = database.continueWatchingDao().getById(animeId);
            if (!isContinueWatchingEpisode(current, episodeUrl)) return;
            database.continueWatchingDao().deleteById(animeId);
            continueWatchingCache.computeIfPresent(animeId,
                    (id, cached) -> isContinueWatchingEpisode(cached, episodeUrl) ? null : cached);
            clearContinueSyncState(animeId);
            getSyncEngine().enqueueOperation(new SyncOperation(
                    SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_DELETE, animeId, null, 0));
        });
    }

    static boolean isContinueWatchingEpisode(ContinueWatchingEntity entry, String episodeUrl) {
        if (entry == null || WatchedManager.cleanUrl(episodeUrl).isEmpty()) return false;
        String currentUrl = WatchedManager.cleanUrl(entry.getEpisodeUrl());
        if (currentUrl.isEmpty()) currentUrl = WatchedManager.cleanUrl(entry.getDetailUrl());
        return !currentUrl.isEmpty()
                && WatchedManager.normalize(currentUrl).equals(WatchedManager.normalize(episodeUrl));
    }

    public void removeContinueWatching(String animeId) {
        if (animeId != null) {
            ContinueWatchingEntity removed = continueWatchingCache.remove(animeId);
            if (removed != null && removed.getEpisodeUrl() != null) {
                String clean = WatchedManager.cleanUrl(removed.getEpisodeUrl());
                episodeProgressCache.remove(clean);
            }
        }
        if (isMainThread()) {
            executeAsync(() -> removeContinueWatching(animeId));
            return;
        }
        database.continueWatchingDao().deleteById(animeId);
        clearContinueSyncState(animeId);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_DELETE,
                animeId, null, 0));
    }

    public List<ContinueWatchingEntity> getContinueWatching() {
        if (isMainThread()) {
            List<ContinueWatchingEntity> list = new ArrayList<>(continueWatchingCache.values());
            list.sort((a, b) -> Long.compare(b.getLastWatchedAt(), a.getLastWatchedAt()));
            return list;
        }
        List<ContinueWatchingEntity> list = database.continueWatchingDao().getAll();
        continueWatchingCache.clear();
        for (ContinueWatchingEntity cw : list) {
            if (cw != null && cw.getAnimeId() != null) {
                continueWatchingCache.put(cw.getAnimeId(), cw);
            }
        }
        return list;
    }

    public LiveData<List<ContinueWatchingEntity>> getContinueWatchingLive() {
        return database.continueWatchingDao().getAllLive();
    }

    public void getContinueWatchingAsync(ResultCallback<List<ContinueWatchingEntity>> callback) {
        executeAsync(() -> {
            List<ContinueWatchingEntity> result = database.continueWatchingDao().getAll();
            continueWatchingCache.clear();
            for (ContinueWatchingEntity cw : result) {
                if (cw != null && cw.getAnimeId() != null) {
                    continueWatchingCache.put(cw.getAnimeId(), cw);
                }
            }
            if (result != null) {
                result.sort((a, b) -> Long.compare(b.getLastWatchedAt(), a.getLastWatchedAt()));
            }
            if (callback != null) callback.onResult(result);
        });
    }

    public ContinueWatchingEntity getContinueWatchingEntry(String animeId) {
        if (animeId == null) return null;
        ContinueWatchingEntity cached = continueWatchingCache.get(animeId);
        if (cached != null) return cached;
        if (isMainThread()) return null;
        return database.continueWatchingDao().getById(animeId);
    }

    public List<ContinueWatchingEntity> getContinueWatchingWithNewEpisodes() {
        if (isMainThread()) {
            List<ContinueWatchingEntity> res = new ArrayList<>();
            for (ContinueWatchingEntity e : continueWatchingCache.values()) {
                if (e != null && e.isHasNewEpisode()) res.add(e);
            }
            res.sort((a, b) -> Long.compare(b.getLastWatchedAt(), a.getLastWatchedAt()));
            return res;
        }
        return database.continueWatchingDao().getWithNewEpisodes();
    }

    // ============================================================
    // EPISODIOS VISTOS
    // ============================================================

    public void markEpisodeWatched(WatchedEpisodeEntity entity) {
        if (entity != null && entity.getEpisodeUrl() != null) {
            String clean = WatchedManager.cleanUrl(entity.getEpisodeUrl());
            if (!clean.isEmpty()) watchedEpisodeCache.put(clean, true);
        }
        if (isMainThread()) {
            executeAsync(() -> markEpisodeWatched(entity));
            return;
        }
        if (!database.watchedEpisodeDao().isWatched(entity.getEpisodeUrl())) {
            entity.setUpdatedAt(System.currentTimeMillis());
            entity.setVersion(1);
            database.watchedEpisodeDao().insert(entity);
            getSyncEngine().enqueueOperation(new SyncOperation(
                    SyncOperation.TYPE_WATCHED, SyncOperation.ACTION_SET,
                    entity.getEpisodeUrl(), null, 0));
        }
    }

    public boolean isEpisodeWatched(String episodeUrl) {
        if (episodeUrl == null) return false;
        String clean = WatchedManager.cleanUrl(episodeUrl);
        if (clean.isEmpty()) return false;
        Boolean cached = watchedEpisodeCache.get(clean);
        if (cached != null) return cached;
        if (isMainThread()) return false;
        boolean watched = database.watchedEpisodeDao().isWatched(clean);
        watchedEpisodeCache.put(clean, watched);
        return watched;
    }

    public void unmarkEpisodeWatched(String episodeUrl) {
        if (episodeUrl != null) {
            String clean = WatchedManager.cleanUrl(episodeUrl);
            if (!clean.isEmpty()) watchedEpisodeCache.remove(clean);
        }
        if (isMainThread()) {
            executeAsync(() -> unmarkEpisodeWatched(episodeUrl));
            return;
        }
        database.watchedEpisodeDao().deleteByUrl(episodeUrl);
        String baseUrl = WatchedManager.getAnimeBaseUrl(episodeUrl);
        updateAnimeCompletion(new AnimeItem(null, "", null, baseUrl, 0), null, false, false);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_WATCHED, SyncOperation.ACTION_DELETE,
                episodeUrl, null, 0));
    }

    public List<WatchedEpisodeEntity> getWatchedEpisodes() {
        if (isMainThread()) return new ArrayList<>();
        return database.watchedEpisodeDao().getAll();
    }

    public LiveData<List<WatchedEpisodeEntity>> getWatchedEpisodesLive() {
        return database.watchedEpisodeDao().getAllLive();
    }

    public List<WatchedEpisodeEntity> getWatchedEpisodesForAnime(String animeDetailUrl) {
        if (isMainThread()) return new ArrayList<>();
        return database.watchedEpisodeDao().getByAnime(animeDetailUrl);
    }

    /**
     * Obtiene episodios vistos que NO están sincronizados con la nube.
     * Útil para subir solo los pendientes.
     */
    public List<WatchedEpisodeEntity> getUnsyncedWatchedEpisodes() {
        if (isMainThread()) return new ArrayList<>();
        return database.watchedEpisodeDao().getUnsynced();
    }

    /**
     * Obtiene episodios vistos pendientes de reintento (fallaron hasta 3 veces).
     */
    public List<WatchedEpisodeEntity> getPendingRetryWatchedEpisodes() {
        if (isMainThread()) return new ArrayList<>();
        return database.watchedEpisodeDao().getPendingRetry();
    }

    /**
     * Cuenta cuántos episodios vistos están sin sincronizar.
     */
    public int countUnsyncedWatchedEpisodes() {
        if (isMainThread()) return 0;
        return database.watchedEpisodeDao().countUnsynced();
    }

    public void replaceAllWatchedEpisodes(List<WatchedEpisodeEntity> entities) {
        if (isMainThread()) {
            executeAsync(() -> replaceAllWatchedEpisodes(entities));
            return;
        }
        database.runInTransaction(() -> {
            database.watchedEpisodeDao().deleteAll();
            database.watchedEpisodeDao().insertAll(entities);
        });
    }

    // ============================================================
    // MARCADO COMO COMPLETADO
    // ============================================================

    /**
     * Marca un anime como completado.
     * Reemplaza a CompletedManager.addCompleted()
     */
    public void markAnimeCompleted(String animeId) {
        if (isMainThread()) {
            executeAsync(() -> markAnimeCompleted(animeId));
            return;
        }
        WatchHistoryEntity entry = database.watchHistoryDao().getById(animeId);
        if (entry != null) markAnimeCompleted(entry);
    }

    public void markAnimeCompleted(WatchHistoryEntity completedEntry) {
        if (completedEntry == null || completedEntry.getAnimeId() == null) return;
        if (isMainThread()) {
            executeAsync(() -> markAnimeCompleted(completedEntry));
            return;
        }
        AnimeItem item = new AnimeItem(completedEntry.getTitulo(), "Completado", completedEntry.getImagenUrl(), completedEntry.getDetailUrl(), 0);
        item.setFuente(completedEntry.getFuente());
        updateAnimeCompletion(item, completedEntry.getCompletionEvidenceJson(), true, false);
    }

    public boolean isAnimeCompleted(String animeId) {
        if (isMainThread()) return false;
        WatchHistoryEntity entry = database.watchHistoryDao().getById(animeId);
        return com.example.anime.CompletedManager.hasValidatedCompletion(context, entry);
    }

    // ============================================================
    // LIMPIAR TODOS LOS DATOS (para cierre de sesión)
    // ============================================================

    /**
     * Elimina todos los datos de usuario en Room (favoritos, historial,
     * continuar viendo, episodios vistos, cola de sync).
     * Se ejecuta en una transacción atómica.
     */
    public void clearAllUserData() {
        if (isMainThread()) {
            executeAsync(this::clearAllUserData);
            return;
        }
        try {
            getSyncEngine().flushAndSync(30_000L);
        } catch (Exception e) {
            Log.w(TAG, "Error flushing sync before clear: " + e.getMessage());
        }
        List<SyncOperation> pendingPlaybackResets = database.syncQueue().getPendingPlaybackResets();
        database.runInTransaction(() -> {
            database.favoriteAnimeDao().deleteAll();
            database.watchHistoryDao().deleteAll();
            database.continueWatchingDao().deleteAll();
            database.watchedEpisodeDao().deleteAll();
            database.episodeHistoryDao().deleteAll();
            database.syncQueue().clear();
            database.syncQueue().enqueueAll(pendingPlaybackResets);
            com.example.anime.tracking.WatchTrackingRepository.get(context).clear();
            context.getSharedPreferences("watch_tracking_scheduler", Context.MODE_PRIVATE).edit().clear().apply();
        });
        continueWatchingCache.clear();
        episodeProgressCache.clear();
        episodeDurationCache.clear();
        watchedEpisodeCache.clear();
        favoriteCache.clear();
        favoriteCanonicalKeys.clear();
        lastContinueSyncAtMs.clear();
        lastContinueSyncProgressMs.clear();
        lastContinueSyncEpisode.clear();
        lastHistorySyncAtMs.clear();
        lastHistorySyncProgressMs.clear();
        lastHistorySyncEpisode.clear();
        Log.d(TAG, "All user data cleared after flush");
    }

    // ============================================================
    // TRANSACCIONES ATÓMICAS (para sync masivo)
    // ============================================================

    public void executeInTransaction(Runnable transaction) {
        database.runInTransaction(transaction);
    }

    /**
     * Normaliza una URL para usarla como ID (consistente con FirestoreService).
     */
    public static String normalizeUrlToId(String url) {
        return FirestoreService.normalizeUrlToId(url);
    }

    private boolean shouldEnqueueContinueSync(ContinueWatchingEntity entity,
                                              ContinueWatchingEntity previous,
                                              long now) {
        if (entity == null) return false;
        String animeId = entity.getAnimeId();
        if (animeId == null || animeId.trim().isEmpty()) return true;

        if (previous == null) return true;

        if (previous.getEpisodeNumber() != entity.getEpisodeNumber()) return true;
        if (!sameNormalizedEpisodeUrl(previous.getEpisodeUrl(), entity.getEpisodeUrl())) return true;
        if (previous.isHasNewEpisode() != entity.isHasNewEpisode()) return true;
        if (previous.getReplayStartedAt() != entity.getReplayStartedAt()) return true;

        Long lastAt = lastContinueSyncAtMs.get(animeId);
        Long lastProgress = lastContinueSyncProgressMs.get(animeId);
        Integer lastEpisode = lastContinueSyncEpisode.get(animeId);

        if (lastAt == null || lastProgress == null || lastEpisode == null) return true;
        if (lastEpisode != entity.getEpisodeNumber()) return true;

        long progressDelta = Math.abs(entity.getProgressMs() - lastProgress);
        if (progressDelta >= CONTINUE_SYNC_MIN_PROGRESS_DELTA_MS) return true;

        return (now - lastAt) >= CONTINUE_SYNC_MIN_INTERVAL_MS;
    }

    private void rememberContinueSyncState(ContinueWatchingEntity entity, long now) {
        String animeId = entity != null ? entity.getAnimeId() : null;
        if (animeId == null || animeId.trim().isEmpty()) return;
        lastContinueSyncAtMs.put(animeId, now);
        lastContinueSyncProgressMs.put(animeId, entity.getProgressMs());
        lastContinueSyncEpisode.put(animeId, entity.getEpisodeNumber());
    }

    private void clearContinueSyncState(String animeId) {
        if (animeId == null || animeId.trim().isEmpty()) return;
        lastContinueSyncAtMs.remove(animeId);
        lastContinueSyncProgressMs.remove(animeId);
        lastContinueSyncEpisode.remove(animeId);
    }

    private boolean shouldEnqueueHistorySync(WatchHistoryEntity entity,
                                             WatchHistoryEntity previous,
                                             long now) {
        if (entity == null) return false;
        String animeId = entity.getAnimeId();
        if (animeId == null || animeId.trim().isEmpty()) return true;

        if (previous == null) return true;
        if (previous.isCompleted() != entity.isCompleted()) return true;
        if (previous.getEpisodeNumber() != entity.getEpisodeNumber()) return true;
        if (!sameNormalizedEpisodeUrl(previous.getLastEpisodeUrl(), entity.getLastEpisodeUrl())) return true;

        Long lastAt = lastHistorySyncAtMs.get(animeId);
        Long lastProgress = lastHistorySyncProgressMs.get(animeId);
        Integer lastEpisode = lastHistorySyncEpisode.get(animeId);

        if (lastAt == null || lastProgress == null || lastEpisode == null) return true;
        if (lastEpisode != entity.getEpisodeNumber()) return true;

        long progressDelta = Math.abs(entity.getProgressMs() - lastProgress);
        if (progressDelta >= HISTORY_SYNC_MIN_PROGRESS_DELTA_MS) return true;

        return (now - lastAt) >= HISTORY_SYNC_MIN_INTERVAL_MS;
    }

    private void rememberHistorySyncState(WatchHistoryEntity entity, long now) {
        String animeId = entity != null ? entity.getAnimeId() : null;
        if (animeId == null || animeId.trim().isEmpty()) return;
        lastHistorySyncAtMs.put(animeId, now);
        lastHistorySyncProgressMs.put(animeId, entity.getProgressMs());
        lastHistorySyncEpisode.put(animeId, entity.getEpisodeNumber());
    }

    private void clearHistorySyncState(String animeId) {
        if (animeId == null || animeId.trim().isEmpty()) return;
        lastHistorySyncAtMs.remove(animeId);
        lastHistorySyncProgressMs.remove(animeId);
        lastHistorySyncEpisode.remove(animeId);
    }

    private boolean sameNormalizedEpisodeUrl(String left, String right) {
        String a = WatchedManager.cleanUrl(left);
        String b = WatchedManager.cleanUrl(right);
        return a.equals(b);
    }

    private static void copyCompletion(WatchHistoryEntity target, WatchHistoryEntity source) {
        target.setCompleted(source.isCompleted());
        target.setCompletedAt(source.getCompletedAt());
        target.setCompletionUpdatedAt(source.getCompletionUpdatedAt());
        target.setCompletionEvidenceJson(source.getCompletionEvidenceJson());
    }

    /** Serial persistence operation: preserve playback data while publishing a validated decision/revocation. */
    public void updateAnimeCompletion(AnimeItem item, String evidenceJson, boolean completed, boolean legacyCandidate) {
        if (item == null) return;
        if (isMainThread()) {
            executeAsync(() -> updateAnimeCompletion(item, evidenceJson, completed, legacyCandidate));
            return;
        }
        if (completed) {
            com.example.anime.completion.CompletionEvidence proof = com.example.anime.completion.CompletionEvidence.fromJson(evidenceJson);
            if (proof == null || proof.evaluate(url -> WatchedManager.isWatched(context, url, item.getTitulo()))
                    != com.example.anime.completion.CompletionEvidence.Verdict.COMPLETE) return;
        }
        List<WatchHistoryEntity> matches = new ArrayList<>();
        for (WatchHistoryEntity row : database.watchHistoryDao().getAll()) {
            if (com.example.anime.utils.CanonicalAnimeUtil.isSameTrackedAnime(
                    row.getTitulo(), row.getDetailUrl(), item.getTitulo(), item.getDetailUrl())) matches.add(row);
        }
        if (matches.isEmpty() && (completed || legacyCandidate)) {
            String id = com.example.anime.utils.CanonicalAnimeUtil.getCanonicalAnimeId(item.getTitulo(), item.getDetailUrl());
            if (id.isEmpty()) return;
            matches.add(new WatchHistoryEntity(id, item.getTitulo(), item.getImagenUrl(), item.getDetailUrl(), item.getFuente()));
        }
        long now = System.currentTimeMillis();
        for (WatchHistoryEntity row : matches) {
            boolean changed = row.isCompleted() != completed || row.getCompletionUpdatedAt() == 0;
            boolean evidenceChanged = !java.util.Objects.equals(evidenceJson, row.getCompletionEvidenceJson());
            if (!changed && !evidenceChanged) continue;
            row.setCompleted(completed);
            row.setCompletedAt(completed ? (row.getCompletedAt() > 0 ? row.getCompletedAt() : now) : 0L);
            if (changed) row.setCompletionUpdatedAt(Math.max(now, row.getCompletionUpdatedAt() + 1));
            row.setCompletionEvidenceJson(evidenceJson);
            row.setUpdatedAt(now);
            row.setVersion(row.getVersion() + 1);
            database.watchHistoryDao().insert(row);
            getSyncEngine().enqueueOperation(new SyncOperation(SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET, row.getAnimeId(), null, 0));
            ContinueWatchingEntity continuing = database.continueWatchingDao().getById(row.getAnimeId());
            if (completed && (continuing == null || continuing.getReplayStartedAt() <= 0L)) {
                database.continueWatchingDao().deleteById(row.getAnimeId());
                continueWatchingCache.remove(row.getAnimeId());
                getSyncEngine().enqueueOperation(new SyncOperation(SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_DELETE, row.getAnimeId(), null, 0));
            }
        }
    }
}
