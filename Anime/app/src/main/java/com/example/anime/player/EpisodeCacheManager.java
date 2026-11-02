package com.example.anime.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.Nullable;

import com.example.anime.AnimeApp;
import com.example.anime.WatchedManager;
import com.example.anime.models.AudioLanguage;
import com.example.anime.models.Server;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JKAnimeScraper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;

/**
 * Gestor modular de caché en memoria (LRU) y caché en disco para datos de episodios.
 * Extraído de EpisodeDetailActivity para desacoplar I/O y serialización JSON.
 */
public final class EpisodeCacheManager {

    private static final String TAG = "EpisodeCacheManager";

    public static final long EPISODE_CACHE_TTL_MS = 6 * 60 * 1000L;
    public static final String EPISODE_DISK_CACHE_PREFS = "av1_episode_disk_cache";
    public static final long EPISODE_DISK_CACHE_TTL_MS = 4 * 60 * 60 * 1000L;
    public static final int EPISODE_DISK_CACHE_VERSION = 2;
    public static final int EPISODE_CACHE_MAX_ENTRIES = 40;

    private static final Set<String> PREWARM_IN_FLIGHT = new HashSet<>();

    private static final Map<String, CachedEpisodeData> EPISODE_DATA_CACHE = new LinkedHashMap<String, CachedEpisodeData>(
            EPISODE_CACHE_MAX_ENTRIES + 1, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CachedEpisodeData> eldest) {
            return size() > EPISODE_CACHE_MAX_ENTRIES;
        }
    };

    public static class CachedEpisodeData {
        public final JKAnimeScraper.EpisodeData data;
        public final long savedAtMs;
        public final boolean fromAv1;

        public CachedEpisodeData(JKAnimeScraper.EpisodeData data, long savedAtMs, boolean fromAv1) {
            this.data = data;
            this.savedAtMs = savedAtMs;
            this.fromAv1 = fromAv1;
        }
    }

    private EpisodeCacheManager() {
        // Utility class
    }

    public static String normalizeEpisodeCacheKey(String url) {
        return WatchedManager.normalize(url);
    }

    @Nullable
    public static CachedEpisodeData getCachedEpisodeData(Context context, String url, boolean allowDiskCheck) {
        if (url == null || url.isEmpty()) return null;
        String cacheKey = normalizeEpisodeCacheKey(url);
        if (cacheKey.isEmpty()) return null;

        // (a) Memoria primero — siempre rápido
        synchronized (EPISODE_DATA_CACHE) {
            CachedEpisodeData cached = EPISODE_DATA_CACHE.get(cacheKey);
            if (cached != null) {
                if (System.currentTimeMillis() - cached.savedAtMs <= EPISODE_CACHE_TTL_MS) {
                    return cached;
                }
                EPISODE_DATA_CACHE.remove(cacheKey);
            }
        }

        // (b) Disco si está habilitado
        if (allowDiskCheck && context != null) {
            JKAnimeScraper.EpisodeData diskData = loadEpisodeDiskCache(context, cacheKey);
            if (diskData != null) {
                CachedEpisodeData cached = new CachedEpisodeData(diskData, System.currentTimeMillis(), true);
                synchronized (EPISODE_DATA_CACHE) {
                    EPISODE_DATA_CACHE.put(cacheKey, cached);
                }
                Log.d(TAG, "AV1 disk cache hit: " + cacheKey);
                return cached;
            }
        }
        return null;
    }

    public static void invalidate(Context context, String url) {
        if (url == null) return;
        String key = normalizeEpisodeCacheKey(url);
        synchronized (EPISODE_DATA_CACHE) { EPISODE_DATA_CACHE.remove(key); }
        if (context != null) context.getSharedPreferences(EPISODE_DISK_CACHE_PREFS, Context.MODE_PRIVATE)
                .edit().remove(key).apply();
    }

    public static void cacheEpisodeData(Context context, String url, JKAnimeScraper.EpisodeData data, boolean fromAv1) {
        if (url == null || url.isEmpty() || data == null) return;
        String cacheKey = normalizeEpisodeCacheKey(url);
        if (cacheKey.isEmpty()) return;

        synchronized (EPISODE_DATA_CACHE) {
            EPISODE_DATA_CACHE.put(cacheKey, new CachedEpisodeData(data, System.currentTimeMillis(), fromAv1));
        }

        if (fromAv1 && context != null) {
            saveEpisodeDiskCache(context, cacheKey, data);
        }
    }

    public static void saveEpisodeDiskCache(Context context, String url, JKAnimeScraper.EpisodeData data) {
        if (context == null || data == null) return;
        try {
            JSONArray serversJson = new JSONArray();
            if (data.servers != null) {
                for (Server s : data.servers) {
                    JSONObject sj = new JSONObject();
                    sj.put("name", s.getNombre() != null ? s.getNombre() : "");
                    sj.put("url", s.getEmbedUrl() != null ? s.getEmbedUrl() : "");
                    if (s.getLanguage() != null && s.getLanguage().getCode() != null) {
                        sj.put("lang", s.getLanguage().getCode());
                    }
                    serversJson.put(sj);
                }
            }
            JSONObject entry = new JSONObject();
            entry.put("servers", serversJson);
            if (data.availableLanguages != null) {
                JSONArray langCodes = new JSONArray();
                for (AudioLanguage al : data.availableLanguages) {
                    langCodes.put(al.getCode());
                }
                entry.put("languages", langCodes);
            }
            entry.put("titulo", data.titulo != null ? data.titulo : "");
            entry.put("savedAt", System.currentTimeMillis());
            entry.put("_cacheVersion", EPISODE_DISK_CACHE_VERSION);

            String cacheKey = normalizeEpisodeCacheKey(url);
            context.getSharedPreferences(EPISODE_DISK_CACHE_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(cacheKey, entry.toString())
                    .apply();
            Log.d(TAG, "AV1 disk cache saved: " + url + " (" + (data.servers != null ? data.servers.size() : 0) + " servers)");
        } catch (Exception e) {
            Log.w(TAG, "saveEpisodeDiskCache failed: " + e.getMessage());
        }
    }

    @Nullable
    public static JKAnimeScraper.EpisodeData loadEpisodeDiskCache(Context context, String url) {
        if (context == null) return null;
        try {
            String cacheKey = normalizeEpisodeCacheKey(url);
            SharedPreferences prefs = context.getSharedPreferences(EPISODE_DISK_CACHE_PREFS, Context.MODE_PRIVATE);
            String raw = prefs.getString(cacheKey, null);
            if (raw == null) return null;

            JSONObject entry = new JSONObject(raw);
            long savedAt = entry.optLong("savedAt", 0L);
            int version = entry.optInt("_cacheVersion", 0);
            if (version != EPISODE_DISK_CACHE_VERSION) {
                prefs.edit().remove(cacheKey).apply();
                return null;
            }
            if (System.currentTimeMillis() - savedAt > EPISODE_DISK_CACHE_TTL_MS) {
                prefs.edit().remove(cacheKey).apply();
                return null;
            }

            JKAnimeScraper.EpisodeData data = new JKAnimeScraper.EpisodeData();
            data.titulo = entry.optString("titulo", "");
            data.servers = new ArrayList<>();
            data.availableLanguages = new ArrayList<>();

            if (entry.has("languages")) {
                JSONArray langCodes = entry.getJSONArray("languages");
                for (int i = 0; i < langCodes.length(); i++) {
                    String code = langCodes.getString(i);
                    if ("es".equals(code)) data.availableLanguages.add(PlayerLanguageManager.createSpanish());
                    else if ("ja".equals(code)) data.availableLanguages.add(PlayerLanguageManager.createJapanese());
                }
            } else if (entry.optBoolean("isLatino", false)) {
                data.availableLanguages.add(PlayerLanguageManager.createSpanish());
            } else {
                data.availableLanguages.add(PlayerLanguageManager.createJapanese());
            }

            JSONArray serversJson = entry.getJSONArray("servers");
            for (int i = 0; i < serversJson.length(); i++) {
                JSONObject sj = serversJson.getJSONObject(i);
                Server s = new Server(sj.getString("name"),
                        sj.getString("url").replace("player.zilla-networks.com/play/", "player.zilla-networks.com/m3u8/"));
                String langCode = sj.optString("lang", "");
                if ("es".equals(langCode)) {
                    s.setLanguage(PlayerLanguageManager.createSpanish());
                } else if ("ja".equals(langCode)) {
                    s.setLanguage(PlayerLanguageManager.createJapanese());
                }
                data.servers.add(s);
            }
            return data;
        } catch (Exception e) {
            Log.w(TAG, "loadEpisodeDiskCache failed: " + e.getMessage());
            return null;
        }
    }

    public static void prewarmAV1EpisodeCache(
            Context context,
            String episodeUrl,
            ExecutorService backgroundExecutor) {

        if (context == null || backgroundExecutor == null || episodeUrl == null || episodeUrl.isEmpty()) return;
        Context appContext = context.getApplicationContext();
        String cacheKey = normalizeEpisodeCacheKey(episodeUrl);
        if (cacheKey.isEmpty()) return;


        synchronized (PREWARM_IN_FLIGHT) {
            if (!PREWARM_IN_FLIGHT.add(cacheKey)) {
                Log.d(TAG, "Prewarm skip (in-flight): " + cacheKey);
                return;
            }
        }

        backgroundExecutor.execute(() -> {
            try {
                if (com.example.anime.ContinueWatchingTracker.isPlaybackSessionActive()) return;
                try {
                    String raw = appContext.getSharedPreferences(EPISODE_DISK_CACHE_PREFS, Context.MODE_PRIVATE)
                            .getString(cacheKey, null);
                    if (raw != null) {
                        JSONObject entry = new JSONObject(raw);
                        long savedAt = entry.optLong("savedAt", 0L);
                        int version = entry.optInt("_cacheVersion", 0);
                        if (version == EPISODE_DISK_CACHE_VERSION && System.currentTimeMillis() - savedAt < EPISODE_DISK_CACHE_TTL_MS) {
                            Log.d(TAG, "Prewarm skip (disk cache fresh): " + cacheKey);
                            return;
                        }
                    }
                } catch (Exception ignored) {}
                Log.d(TAG, "Prewarm AV1: " + cacheKey);
                AnimeAV1Scraper.EpisodeData av1Data = AnimeAV1Scraper.getEpisodeData(episodeUrl);
                if (av1Data == null || av1Data.servers == null || av1Data.servers.isEmpty()) return;

                JSONArray serversJson = new JSONArray();
                for (Server s : av1Data.servers) {
                    JSONObject sj = new JSONObject();
                    sj.put("name", s.getNombre() != null ? s.getNombre() : "");
                    sj.put("url", s.getEmbedUrl() != null ? s.getEmbedUrl() : "");
                    if (s.getLanguage() != null && s.getLanguage().getCode() != null) {
                        sj.put("lang", s.getLanguage().getCode());
                    }
                    serversJson.put(sj);
                }
                JSONObject entry = new JSONObject();
                entry.put("servers", serversJson);
                if (av1Data.availableLanguages != null) {
                    JSONArray langCodes = new JSONArray();
                    for (AudioLanguage al : av1Data.availableLanguages) {
                        langCodes.put(al.getCode());
                    }
                    entry.put("languages", langCodes);
                }
                entry.put("titulo", av1Data.titulo != null ? av1Data.titulo : "");
                entry.put("savedAt", System.currentTimeMillis());
                entry.put("_cacheVersion", EPISODE_DISK_CACHE_VERSION);

                appContext.getSharedPreferences(EPISODE_DISK_CACHE_PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(cacheKey, entry.toString())
                        .apply();

                Log.d(TAG, "Prewarm AV1 OK: " + cacheKey + " (" + av1Data.servers.size() + " servers)");
            } catch (Exception e) {
                Log.w(TAG, "Prewarm AV1 failed: " + e.getMessage());
            } finally {
                synchronized (PREWARM_IN_FLIGHT) {
                    PREWARM_IN_FLIGHT.remove(cacheKey);
                }
            }
        });
    }

    public static void evictExpiredDiskCache(Context context) {
        if (context == null) return;
        AnimeApp.APP_IO.execute(() -> {
            try {
                SharedPreferences prefs = context.getSharedPreferences(EPISODE_DISK_CACHE_PREFS, Context.MODE_PRIVATE);
                SharedPreferences.Editor editor = prefs.edit();
                long now = System.currentTimeMillis();
                int removed = 0;
                for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                    try {
                        JSONObject obj = new JSONObject((String) entry.getValue());
                        if (now - obj.optLong("savedAt", 0L) > EPISODE_DISK_CACHE_TTL_MS) {
                            editor.remove(entry.getKey());
                            removed++;
                        }
                    } catch (Exception ignored) {}
                }
                if (removed > 0) {
                    editor.apply();
                    Log.d(TAG, "Disk cache evicted: " + removed + " entries");
                }
            } catch (Exception e) {
                Log.w(TAG, "evictExpiredDiskCache failed: " + e.getMessage());
            }
        });
    }
}
