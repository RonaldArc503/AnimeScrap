package com.example.anime;

import android.content.Context;

import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.models.AnimeItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Historial de episodios vistos con metadata y progreso.
 * Bridge: tambiÃ©n guarda en Room para que SyncManager pueda sincronizar a Firestore.
 */
public class WatchedHistoryManager {

    private static final String PREFS_NAME = "watched_history";
    private static final String KEY_HISTORY = "watched_history_json";
    private static final int MAX_HISTORY = 200;
    private static final int CACHE_VERSION = 1;

    private WatchedHistoryManager() {}

    public static class WatchedEntry {
        public final String title;
        public final String episode;
        public final String imageUrl;
        public final String detailUrl;
        public final String fuente;
        public final long progressMs;
        public final long watchedAt;

        public WatchedEntry(String title,
                            String episode,
                            String imageUrl,
                            String detailUrl,
                            String fuente,
                            long progressMs,
                            long watchedAt) {
            this.title = title;
            this.episode = episode;
            this.imageUrl = imageUrl;
            this.detailUrl = detailUrl;
            this.fuente = fuente;
            this.progressMs = progressMs;
            this.watchedAt = watchedAt;
        }
    }

    public static void addWatchedEpisode(Context ctx, AnimeItem item, long progressMs) {
        if (ctx == null || item == null) return;
        String cleanUrl = WatchedManager.cleanUrl(item.getDetailUrl());
        if (cleanUrl.isEmpty()) return;

        long safeProgress = progressMs > 0 ? progressMs
                : ContinueWatchingManager.getSavedProgressMs(ctx, cleanUrl);

        WatchedEntry entry = new WatchedEntry(
                safeText(item.getTitulo()),
                safeText(item.getEpisodio()),
                safeText(item.getImagenUrl()),
                cleanUrl,
                safeText(item.getFuente()),
                safeProgress,
                System.currentTimeMillis()
        );

        List<WatchedEntry> list = getWatchedHistory(ctx);
        List<WatchedEntry> merged = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        merged.add(entry);
        seen.add(cleanUrl);

        for (WatchedEntry e : list) {
            if (e == null || e.detailUrl == null) continue;
            if (seen.contains(e.detailUrl)) continue;
            if (com.example.anime.utils.CanonicalAnimeUtil.isSameTrackedAnime(e.title, e.detailUrl, item.getTitulo(), cleanUrl)) continue;
            merged.add(e);
            seen.add(e.detailUrl);
        }

        if (merged.size() > MAX_HISTORY) {
            merged = merged.subList(0, MAX_HISTORY);
        }

        save(ctx, merged);

        // BRIDGE: Guardar tambiÃ©n en Room para que SyncManager sincronice a Firestore
        bridgeToRoom(ctx, item, safeProgress, cleanUrl);
    }

    /**
     * Guarda el episodio visto en Room (LocalPersistenceManager) como WatchHistoryEntity.
     */
    private static void bridgeToRoom(Context ctx, AnimeItem item, long progressMs, String cleanUrl) {
        try {
            String animeBaseUrl = getAnimeBaseUrl(cleanUrl);
            String canonicalAnimeId = com.example.anime.tracking.WatchTrackingRepository.get(ctx).identity(item.getTitulo(), cleanUrl);
            String animeId = !canonicalAnimeId.isEmpty() ? canonicalAnimeId
                    : LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);
            WatchHistoryEntity historyEntity = new WatchHistoryEntity(
                    animeId,
                    item.getTitulo(),
                    item.getImagenUrl(),
                    animeBaseUrl,
                    item.getFuente()
            );
            historyEntity.setProgressMs(progressMs);
            historyEntity.setWatchedAt(System.currentTimeMillis());
            // Extraer nÃºmero de episodio
            int epNumber = WatchedManager.extractEpisodeNumber(cleanUrl);
            if (epNumber > 0) {
                historyEntity.setEpisodeNumber(epNumber);
                historyEntity.setLastEpisodeNumber(epNumber);
            }
            historyEntity.setLastEpisodeUrl(cleanUrl);
            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(ctx);
            persistence.executeAsync(() -> persistence.saveProgress(historyEntity));
            android.util.Log.d("WatchedHistoryManager", "Bridge to Room: " + cleanUrl);
        } catch (Exception e) {
            android.util.Log.w("WatchedHistoryManager", "Bridge to Room failed: " + e.getMessage());
        }
    }

    public static void clearHistory(Context ctx) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_HISTORY)
                .apply();
    }

    public static void removeWatchedEpisode(Context ctx, String detailUrl, String title) {
        if (ctx == null || detailUrl == null) return;
        String cleanUrl = WatchedManager.cleanUrl(detailUrl);
        List<WatchedEntry> list = getWatchedHistory(ctx);
        List<WatchedEntry> updated = new ArrayList<>();
        for (WatchedEntry entry : list) {
            if (entry == null) continue;
            if (entry.detailUrl != null && WatchedManager.cleanUrl(entry.detailUrl).equals(cleanUrl)) continue;
            if (title != null && com.example.anime.utils.CanonicalAnimeUtil.isSameTrackedAnime(entry.title, entry.detailUrl, title, cleanUrl)) continue;
            updated.add(entry);
        }
        save(ctx, updated);

        // Remover también de Room
        try {
            String animeBaseUrl = getAnimeBaseUrl(cleanUrl);
            String canonicalAnimeId = com.example.anime.tracking.WatchTrackingRepository.get(ctx).identity(title, cleanUrl);
            String animeId = !canonicalAnimeId.isEmpty() ? canonicalAnimeId
                    : LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);
            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(ctx);
            persistence.executeAsync(() -> persistence.getDatabase().watchHistoryDao().deleteById(animeId));
        } catch (Exception e) {
            android.util.Log.w("WatchedHistoryManager", "Room delete failed: " + e.getMessage());
        }
    }

    public static List<WatchedEntry> getWatchedHistory(Context ctx) {
        String json = getWatchedHistoryJson(ctx);
        List<WatchedEntry> list = new ArrayList<>();
        try {
            JSONObject wrapper = new JSONObject(json);
            if (wrapper.has("_cacheVersion")) {
                int version = wrapper.optInt("_cacheVersion", 0);
                if (version != CACHE_VERSION) return list;
                json = wrapper.getJSONArray("data").toString();
            }
        } catch (Exception ignored) {}
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String detailUrl = obj.optString("detailUrl", "").trim();
                if (detailUrl.isEmpty()) continue;

                list.add(new WatchedEntry(
                        obj.optString("titulo", ""),
                        obj.optString("episodio", ""),
                        obj.optString("imagenUrl", ""),
                        detailUrl,
                        obj.optString("fuente", ""),
                        obj.optLong("progressMs", 0L),
                        obj.optLong("watchedAt", 0L)
                ));
            }
        } catch (Exception ignored) {}

        List<WatchedEntry> deduplicated = new ArrayList<>();
        for (WatchedEntry entry : list) {
            if (entry == null || entry.detailUrl == null) continue;
            boolean exists = false;
            for (int i = 0; i < deduplicated.size(); i++) {
                WatchedEntry existing = deduplicated.get(i);
                if (com.example.anime.utils.CanonicalAnimeUtil.isSameTrackedAnime(
                        existing.title, existing.detailUrl, entry.title, entry.detailUrl)) {
                    exists = true;
                    if (entry.watchedAt > existing.watchedAt) {
                        deduplicated.set(i, entry);
                    }
                    break;
                }
            }
            if (!exists) {
                deduplicated.add(entry);
            }
        }

        Collections.sort(deduplicated, (a, b) -> Long.compare(b.watchedAt, a.watchedAt));
        return deduplicated;
    }

    public static String getWatchedHistoryJson(Context ctx) {
        if (ctx == null) return "[]";
        String raw = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_HISTORY, "[]");
        try {
            JSONObject wrapper = new JSONObject(raw);
            if (wrapper.has("_cacheVersion")) {
                return wrapper.getJSONArray("data").toString();
            }
        } catch (Exception ignored) {}
        return raw;
    }

    public static void replaceWatchedHistoryFromJson(Context ctx, String json) {
        if (ctx == null) return;
        String safeJson = "[]";
        if (json != null && !json.trim().isEmpty()) {
            try {
                JSONArray arr = new JSONArray(json);
                JSONObject wrapper = new JSONObject();
                wrapper.put("_cacheVersion", CACHE_VERSION);
                wrapper.put("data", arr);
                safeJson = wrapper.toString();
            } catch (Exception ignored) {
                safeJson = "[]";
            }
        }
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_HISTORY, safeJson)
                .apply();
    }

    private static void save(Context ctx, List<WatchedEntry> list) {
        JSONArray arr = new JSONArray();
        for (WatchedEntry entry : list) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("titulo", safeText(entry.title));
                obj.put("episodio", safeText(entry.episode));
                obj.put("imagenUrl", safeText(entry.imageUrl));
                obj.put("detailUrl", safeText(entry.detailUrl));
                obj.put("fuente", safeText(entry.fuente));
                obj.put("progressMs", entry.progressMs);
                obj.put("watchedAt", entry.watchedAt);
                arr.put(obj);
            } catch (Exception ignored) {}
        }
        try {
            JSONObject wrapper = new JSONObject();
            wrapper.put("_cacheVersion", CACHE_VERSION);
            wrapper.put("data", arr);
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString(KEY_HISTORY, wrapper.toString()).apply();
        } catch (Exception ignored) {
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString(KEY_HISTORY, arr.toString()).apply();
        }
    }

    private static String safeText(String value) {
        return value == null ? "" : value;
    }

    private static String getAnimeBaseUrl(String url) {
        return WatchedManager.getAnimeBaseUrl(url);
    }
}
