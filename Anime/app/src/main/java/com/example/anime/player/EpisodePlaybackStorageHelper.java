package com.example.anime.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.Nullable;

import com.example.anime.ContinueWatchingManager;
import com.example.anime.WatchedManager;
import com.example.anime.auth.LocalAccountData;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.utils.CanonicalAnimeUtil;

import java.util.List;

/**
 * Helper desacoplado para persistencia en SharedPreferences del reproductor:
 * - Progreso de reproducciÃ³n en milisegundos y segundos.
 * - Servidor preferido / exitoso por episodio.
 * - Registro de episodios pendientes vistos (regla del 5%).
 *
 * ExtraÃ­do de EpisodeDetailActivity para modularizaciÃ³n quirÃºrgica segura.
 */
public class EpisodePlaybackStorageHelper {
    /** Limite de E/S del progreso; los contratos de Room y preferencias no cambian. */
    public interface ProgressStore {
        boolean write(long progressMs, String url);
        long read(String url, AnimeItem item);
        void clear(String url);
        void enqueue(EpisodeProgressSnapshot episode, long progressMs, boolean forceCloud, Runnable afterSave);
        void sync();
    }

    public static final class AndroidProgressStore implements ProgressStore {
        private final Context context;
        private final LocalPersistenceManager local;
        private final long librarySession = LocalAccountData.generation();
        public AndroidProgressStore(Context context, LocalPersistenceManager local) {
            this.context = context.getApplicationContext();
            this.local = local;
        }
        @Override public boolean write(long ms, String url) {
            return LocalAccountData.isCurrent(librarySession)
                    && saveProgressMsToPreferences(context, ms, url);
        }
        @Override public long read(String url, AnimeItem item) {
            return LocalAccountData.isCurrent(librarySession)
                    ? getSavedProgressMsForUrl(context, url, item, local) : 0;
        }
        @Override public void clear(String url) {
            if (LocalAccountData.isCurrent(librarySession)) clearProgressForUrl(context, url);
        }
        @Override public void sync() {
            if (LocalAccountData.isCurrent(librarySession)) {
                com.example.anime.data.sync.SyncEngine.getInstance(context).processQueue();
            }
        }

        @Override public void enqueue(EpisodeProgressSnapshot snapshot, long progressMs, boolean forceCloudSync, Runnable afterSave) {
            if (local == null || !LocalAccountData.isCurrent(librarySession)) return;
            long capturedAt = System.currentTimeMillis();
            local.executeAsync(() -> {
                if (!LocalAccountData.isCurrent(librarySession)) return;
                android.os.Trace.beginSection("Episode.progress.room");
                try {
                    String cleanEpisodeUrl = WatchedManager.cleanUrl(snapshot.url);
                    String canonicalId = com.example.anime.tracking.WatchTrackingRepository.get(context)
                            .identity(snapshot.title, cleanEpisodeUrl);
                    String animeId = !canonicalId.isEmpty() ? canonicalId
                            : LocalPersistenceManager.normalizeUrlToId(EpisodeUrlHelper.getAnimeBaseUrl(cleanEpisodeUrl));
                    long durationMs = snapshot.durationMs > 0L ? snapshot.durationMs
                            : ContinueWatchingManager.getSavedDurationMs(context, cleanEpisodeUrl);
                    EpisodeProgressSnapshot.Records records = snapshot.records(animeId, progressMs, durationMs, capturedAt);
                    if (snapshot.replayStartedAt > 0L) {
                        local.saveContinueWatching(records.continuing, forceCloudSync);
                        afterSave.run();
                        return;
                    }
                    if (durationMs > 0L) ContinueWatchingManager.saveDurationMs(context, cleanEpisodeUrl, durationMs);
                    local.saveProgress(records.history, forceCloudSync);
                    local.updateEpisodeHistoryProgress(cleanEpisodeUrl, progressMs);
                    local.saveContinueWatching(records.continuing, forceCloudSync);
                    afterSave.run();
                } catch (Exception e) {
                    Log.w(TAG, "Error saving playback snapshot", e);
                } finally {
                    android.os.Trace.endSection();
                }
            });
        }
    }


    private static final String TAG = "EpisodePlaybackStorage";

    public static final String PREFS_NAME = "video_progress";
    public static final String PREF_KEY_PROGRESS_MS_PREFIX = "progress_ms_";
    public static final String PREF_KEY_PROGRESS_SEC_PREFIX = "progress_sec_";
    public static final String PREF_KEY_SUCCESS_SERVER_URL_PREFIX = "success_server_url_";
    public static final String PREF_KEY_SUCCESS_SERVER_NAME_PREFIX = "success_server_name_";

    public static final String PREF_PENDING_WATCH = "PendingWatchedPrefs";
    public static final String KEY_PENDING_URL = "pending_url";
    public static final String KEY_PENDING_TITLE = "pending_title";

    public static String getNormalizedEpisodeIdentity(@Nullable String detailUrl) {
        if (detailUrl == null) return null;
        String clean = detailUrl.trim();
        int qIndex = clean.indexOf('?'); if (qIndex >= 0) clean = clean.substring(0, qIndex);
        int hIndex = clean.indexOf('#'); if (hIndex >= 0) clean = clean.substring(0, hIndex);
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        return clean;
    }

    public static String getProgressMsKey(@Nullable String detailUrl) {
        String ei = getNormalizedEpisodeIdentity(detailUrl);
        if (ei == null) return null;
        return PREF_KEY_PROGRESS_MS_PREFIX + ei;
    }

    public static String getProgressSecKey(@Nullable String detailUrl) {
        String ei = getNormalizedEpisodeIdentity(detailUrl);
        if (ei == null) return null;
        return PREF_KEY_PROGRESS_SEC_PREFIX + ei;
    }

    public static String getSuccessfulServerUrlKey(@Nullable String detailUrl) {
        if (detailUrl == null) return null;
        String cleanUrl = WatchedManager.cleanUrl(detailUrl);
        return PREF_KEY_SUCCESS_SERVER_URL_PREFIX + (!cleanUrl.isEmpty() ? cleanUrl : detailUrl);
    }

    public static String getSuccessfulServerNameKey(@Nullable String detailUrl) {
        if (detailUrl == null) return null;
        String cleanUrl = WatchedManager.cleanUrl(detailUrl);
        return PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + (!cleanUrl.isEmpty() ? cleanUrl : detailUrl);
    }

    public static String normalizeServerUrl(@Nullable String url) {
        if (url == null) return "";
        String clean = url.trim().toLowerCase();
        int q = clean.indexOf('?'); if (q >= 0) clean = clean.substring(0, q);
        int h = clean.indexOf('#'); if (h >= 0) clean = clean.substring(0, h);
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        return clean;
    }

    public static void saveSuccessfulServerPreference(Context context, @Nullable String detailUrl, @Nullable Server server) {
        if (context == null || detailUrl == null || server == null) return;
        String urlKey = getSuccessfulServerUrlKey(detailUrl);
        String nameKey = getSuccessfulServerNameKey(detailUrl);
        if (urlKey == null || nameKey == null) return;
        String embedUrl = server.getEmbedUrl() == null ? "" : server.getEmbedUrl();
        String name = server.getNombre() == null ? "" : server.getNombre();
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(urlKey, embedUrl)
                .putString(nameKey, name)
                .apply();
        Log.d(TAG, "saveSuccessfulServerPreference: Guardado para [" + detailUrl + "] -> " + name);
    }

    public static void clearSuccessfulServerPreference(Context context, @Nullable String detailUrl) {
        if (context == null || detailUrl == null) return;
        String urlKey = getSuccessfulServerUrlKey(detailUrl);
        String nameKey = getSuccessfulServerNameKey(detailUrl);
        String cleanUrl = WatchedManager.cleanUrl(detailUrl);
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
        if (urlKey != null) editor.remove(urlKey);
        if (nameKey != null) editor.remove(nameKey);
        editor.remove(PREF_KEY_SUCCESS_SERVER_URL_PREFIX + detailUrl);
        editor.remove(PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + detailUrl);
        if (!cleanUrl.isEmpty()) {
            editor.remove(PREF_KEY_SUCCESS_SERVER_URL_PREFIX + cleanUrl);
            editor.remove(PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + cleanUrl);
        }
        editor.apply();
        Log.d(TAG, "clearSuccessfulServerPreference: Limpiado para [" + detailUrl + "]");
    }

    public static int getSavedSuccessfulServerIndex(Context context, @Nullable String detailUrl, @Nullable List<Server> serverList) {
        if (context == null || detailUrl == null || serverList == null || serverList.isEmpty()) return -1;
        String urlKey = getSuccessfulServerUrlKey(detailUrl);
        String nameKey = getSuccessfulServerNameKey(detailUrl);
        if (urlKey == null || nameKey == null) return -1;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String savedUrl = prefs.getString(urlKey, "");
        String savedName = prefs.getString(nameKey, "");
        if (savedUrl.isEmpty() && (savedName == null || savedName.trim().isEmpty())) {
            savedUrl = prefs.getString(PREF_KEY_SUCCESS_SERVER_URL_PREFIX + detailUrl, "");
            savedName = prefs.getString(PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + detailUrl, "");
        }
        if (savedUrl.isEmpty() && (savedName == null || savedName.trim().isEmpty())) {
            return -1;
        }

        // 1. ComparaciÃ³n por URL normalizada
        String normalizedSavedUrl = normalizeServerUrl(savedUrl);
        if (!normalizedSavedUrl.isEmpty()) {
            for (int i = 0; i < serverList.size(); i++) {
                String embed = serverList.get(i).getEmbedUrl();
                if (normalizedSavedUrl.equals(normalizeServerUrl(embed))) return i;
            }
        }

        // 2. ComparaciÃ³n por nombre exacto
        if (savedName != null && !savedName.trim().isEmpty()) {
            for (int i = 0; i < serverList.size(); i++) {
                String name = serverList.get(i).getNombre();
                if (name != null && name.equalsIgnoreCase(savedName)) return i;
            }

            // 3. ComparaciÃ³n por nombre base
            String baseSavedName = savedName.split("\\(")[0].trim().toLowerCase();
            if (!baseSavedName.isEmpty()) {
                for (int i = 0; i < serverList.size(); i++) {
                    String name = serverList.get(i).getNombre();
                    if (name != null) {
                        String baseName = name.split("\\(")[0].trim().toLowerCase();
                        if (baseSavedName.equals(baseName)) return i;
                    }
                }
            }
        }
        return -1;
    }

    public static boolean saveProgressMsToPreferences(Context context, long progressMs, @Nullable String detailUrl) {
        if (context == null || progressMs < 0 || detailUrl == null) return false;
        String cleanDetailUrl = WatchedManager.cleanUrl(detailUrl);
        if (cleanDetailUrl.isEmpty()) return false;

        String msKey = getProgressMsKey(cleanDetailUrl);
        String secKey = getProgressSecKey(cleanDetailUrl);
        if (msKey == null || secKey == null) return false;

        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long previousMs = prefs.getLong(msKey, 0L);
        if (previousMs <= 0L && progressMs < ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS) {
            return false;
        }
        if (previousMs > 0L && progressMs == previousMs) {
            return false;
        }

        float seconds = progressMs / 1000f;
        prefs.edit()
                .putLong(msKey, progressMs)
                .putFloat(secKey, seconds)
                .putFloat(cleanDetailUrl, seconds)
                .apply();
        return true;
    }

    public static long getSavedProgressMsForUrl(
            Context context,
            @Nullable String episodeUrl,
            @Nullable AnimeItem animeItem,
            @Nullable LocalPersistenceManager localPersistenceManager) {
        if (context == null || episodeUrl == null) return 0L;
        String detailUrl = WatchedManager.cleanUrl(episodeUrl);
        if (detailUrl.isEmpty()) return 0L;

        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String msKey = getProgressMsKey(detailUrl);
        if (msKey != null) {
            long ms = prefs.getLong(msKey, 0L);
            if (ms > 0) return ms;
        }

        // Legacy fallback
        long legacyMs = prefs.getLong(PREF_KEY_PROGRESS_MS_PREFIX + detailUrl, 0L);
        if (legacyMs > 0) return legacyMs;

        String secKey = getProgressSecKey(detailUrl);
        float seconds = secKey != null ? prefs.getFloat(secKey, 0f) : 0f;
        if (seconds <= 0f) seconds = prefs.getFloat(PREF_KEY_PROGRESS_SEC_PREFIX + detailUrl, 0f);
        if (seconds <= 0f) seconds = prefs.getFloat(detailUrl, 0f);
        if (seconds > 0f) return (long) (seconds * 1000f);

        // Fallback al animeItem si viene con progreso (ej. de ContinueWatching de cloud)
        if (animeItem != null && animeItem.getProgressMs() > 0L) {
            String currentEp = WatchedManager.cleanUrl(animeItem.getDetailUrl());
            if (currentEp.equals(detailUrl)) {
                return animeItem.getProgressMs();
            }
        }

        // Fallback a LocalPersistenceManager (Room/Memoria sincronizado con la nube)
        try {
            if (localPersistenceManager != null) {
                long roomMs = localPersistenceManager.getEpisodeProgressMs(detailUrl);
                if (roomMs > 0L) {
                    if (msKey != null) prefs.edit().putLong(msKey, roomMs).apply();
                    return roomMs;
                }
            }
        } catch (Exception ignored) {}

        return 0L;
    }

    public static void clearProgressForUrl(Context context, @Nullable String detailUrl) {
        if (context == null || detailUrl == null || detailUrl.trim().isEmpty()) return;
        String cleanUrl = WatchedManager.cleanUrl(detailUrl);
        String msKey = getProgressMsKey(!cleanUrl.isEmpty() ? cleanUrl : detailUrl);
        String secKey = getProgressSecKey(!cleanUrl.isEmpty() ? cleanUrl : detailUrl);
        if (msKey == null || secKey == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().remove(msKey).remove(secKey).remove(detailUrl)
                .remove(PREF_KEY_SUCCESS_SERVER_URL_PREFIX + detailUrl)
                .remove(PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + detailUrl)
                .remove(PREF_KEY_SUCCESS_SERVER_URL_PREFIX + cleanUrl)
                .remove(PREF_KEY_SUCCESS_SERVER_NAME_PREFIX + cleanUrl)
                .apply();
        Log.d(TAG, "Progress cleared for: " + detailUrl);
    }

    public static void savePendingWatchedEpisode(Context context, @Nullable String url, @Nullable String title) {
        if (context == null || url == null || url.trim().isEmpty()) return;
        context.getSharedPreferences(PREF_PENDING_WATCH, Context.MODE_PRIVATE).edit()
                .putString(KEY_PENDING_URL, url)
                .putString(KEY_PENDING_TITLE, title)
                .apply();
    }

    public static void checkAndMarkPendingWatchedEpisode(Context context, @Nullable String fallbackTitle) {
        if (context == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREF_PENDING_WATCH, Context.MODE_PRIVATE);
        String pendingUrl = prefs.getString(KEY_PENDING_URL, null);
        if (pendingUrl != null) {
            String pendingTitle = prefs.getString(KEY_PENDING_TITLE, fallbackTitle != null ? fallbackTitle : "Anime");
            WatchedManager.markWatched(context, pendingUrl, pendingTitle);
            prefs.edit().remove(KEY_PENDING_URL).remove(KEY_PENDING_TITLE).apply();
            Log.d(TAG, "Episodio anterior marcado como visto tras alcanzar 5% del nuevo.");
        }
    }
}
