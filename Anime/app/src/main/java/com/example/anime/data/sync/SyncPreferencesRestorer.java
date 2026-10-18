package com.example.anime.data.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.WatchedHistoryManager;
import com.example.anime.WatchedManager;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SyncPreferencesRestorer {

    private static final String TAG = "SyncPrefsRestorer";

    private static final String PREFS_FAVORITES = "anime_favorites";
    private static final String KEY_FAVORITES = "favorites_list";

    private static final String PREFS_WATCHED_HISTORY = "watched_history";
    private static final String KEY_WATCHED_HISTORY = "watched_history_json";

    private static final String PREFS_COMPLETED = "anime_completed";
    private static final String KEY_COMPLETED = "completed_list";

    private static final String PREFS_WATCHED_EPISODES = "watched_episodes";
    private static final String KEY_WATCHED_URLS = "watched_urls";
    private static final String KEY_WATCHED_CANONICAL = "watched_canonical_episodes";
    private static final String KEY_BACKFILL_V2 = "canonical_backfill_done_v2";

    private static final String PREFS_CONTINUE = "watch_history";
    private static final String KEY_CONTINUE = "history_urls";
    private static final int MAX_CONTINUE_ITEMS = 30;

    private static final String PREFS_NEW_EPISODES = "continue_watching_new_episodes";
    private static final String KEY_NEW_EPISODE_URLS = "new_episode_urls";

    private static final String PREFS_PROGRESS = "video_progress";
    private static final String PREFIX_PROGRESS_MS = "progress_ms_";

    private SyncPreferencesRestorer() {}

    static void restoreFromRoom(Context context, LocalPersistenceManager localPersistenceManager) {
        if (context == null || localPersistenceManager == null) return;
        try {
            List<WatchedEpisodeEntity> watchedEpisodes = localPersistenceManager.getWatchedEpisodes();
            restoreFavorites(context, localPersistenceManager.getFavorites());
            restoreWatchHistory(context, localPersistenceManager.getWatchHistory(), watchedEpisodes);
            restoreCompleted(context, localPersistenceManager.getCompletedHistory());
            restoreContinueWatching(context,
                    localPersistenceManager.getContinueWatching(),
                localPersistenceManager.getWatchHistory(),
                watchedEpisodes);
            restoreWatchedEpisodes(context, watchedEpisodes);
            restoreProgress(context,
                    localPersistenceManager.getWatchHistory(),
                    localPersistenceManager.getContinueWatching(),
                watchedEpisodes);
            Log.d(TAG, "SharedPreferences restored from Room after cloud sync");
        } catch (Exception e) {
            Log.e(TAG, "Failed to restore SharedPreferences from Room", e);
        }
    }

    private static void restoreFavorites(Context context, List<FavoriteAnimeEntity> favorites) {
        JSONArray arr = new JSONArray();
        if (favorites != null) {
            for (FavoriteAnimeEntity item : favorites) {
                if (item == null || isEmpty(item.getDetailUrl())) continue;
                JSONObject obj = new JSONObject();
                put(obj, "titulo", item.getTitulo());
                put(obj, "imagenUrl", item.getImagenUrl());
                put(obj, "detailUrl", item.getDetailUrl());
                put(obj, "episodio", item.getEpisodio());
                put(obj, "sinopsis", item.getSinopsis());
                arr.put(obj);
            }
        }
        context.getSharedPreferences(PREFS_FAVORITES, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_FAVORITES, arr.toString())
                .apply();
    }

    private static void restoreWatchHistory(Context context,
                                            List<WatchHistoryEntity> history,
                                            List<WatchedEpisodeEntity> watchedEpisodes) {
        List<WatchedHistoryManager.WatchedEntry> existing = WatchedHistoryManager.getWatchedHistory(context);
        Map<String, WatchedHistoryManager.WatchedEntry> entryMap = new LinkedHashMap<>();
        if (existing != null) {
            for (WatchedHistoryManager.WatchedEntry e : existing) {
                if (e != null && e.detailUrl != null) {
                    String clean = WatchedManager.cleanUrl(e.detailUrl);
                    if (!clean.isEmpty()) entryMap.put(clean, e);
                }
            }
        }

        Map<String, WatchHistoryEntity> animeMap = new HashMap<>();
        if (history != null) {
            for (WatchHistoryEntity h : history) {
                if (h != null) {
                    if (!isEmpty(h.getAnimeId())) animeMap.put(h.getAnimeId(), h);
                    if (!isEmpty(h.getDetailUrl())) animeMap.put(WatchedManager.cleanUrl(h.getDetailUrl()), h);
                }
            }
        }

        if (watchedEpisodes != null) {
            for (WatchedEpisodeEntity ep : watchedEpisodes) {
                if (ep == null || isEmpty(ep.getEpisodeUrl())) continue;
                String cleanEpUrl = WatchedManager.cleanUrl(ep.getEpisodeUrl());
                if (cleanEpUrl.isEmpty()) continue;

                WatchedHistoryManager.WatchedEntry existingEntry = entryMap.get(cleanEpUrl);
                String title = !isEmpty(ep.getAnimeTitle()) ? ep.getAnimeTitle()
                        : (existingEntry != null && !isEmpty(existingEntry.title) ? existingEntry.title : "");
                String image = !isEmpty(ep.getImageUrl()) ? ep.getImageUrl()
                        : (existingEntry != null && !isEmpty(existingEntry.imageUrl) ? existingEntry.imageUrl : "");
                String fuente = existingEntry != null && !isEmpty(existingEntry.fuente) ? existingEntry.fuente : "";

                if ((isEmpty(title) || isEmpty(image)) && !isEmpty(ep.getAnimeDetailUrl())) {
                    WatchHistoryEntity anime = animeMap.get(WatchedManager.cleanUrl(ep.getAnimeDetailUrl()));
                    if (anime != null) {
                        if (isEmpty(title)) title = anime.getTitulo();
                        if (isEmpty(image)) image = anime.getImagenUrl();
                        if (isEmpty(fuente)) fuente = anime.getFuente();
                    }
                }
                if (isEmpty(fuente)) {
                    fuente = (cleanEpUrl != null && cleanEpUrl.contains("animeav1.com")) ? "AnimeOnlineNinja" : "JKAnime";
                }

                int epNum = ep.getEpisodeNumber() > 0 ? ep.getEpisodeNumber() : WatchedManager.extractEpisodeNumber(cleanEpUrl);
                String epLabel = epNum > 0 ? "Episodio " + epNum : (existingEntry != null ? existingEntry.episode : "Episodio");
                long watchedAt = ep.getWatchedAt() > 0 ? ep.getWatchedAt()
                        : (existingEntry != null && existingEntry.watchedAt > 0 ? existingEntry.watchedAt : System.currentTimeMillis());
                long progressMs = ep.getProgressMs() > 0 ? ep.getProgressMs()
                        : (existingEntry != null ? existingEntry.progressMs : 0L);

                entryMap.put(cleanEpUrl, new WatchedHistoryManager.WatchedEntry(
                        title, epLabel, image, cleanEpUrl, fuente, progressMs, watchedAt
                ));
            }
        }

        if (history != null) {
            for (WatchHistoryEntity h : history) {
                if (h == null) continue;
                String epUrl = !isEmpty(h.getLastEpisodeUrl()) ? h.getLastEpisodeUrl() : h.getDetailUrl();
                if (isEmpty(epUrl)) continue;
                String clean = WatchedManager.cleanUrl(epUrl);
                if (!clean.isEmpty() && !entryMap.containsKey(clean)) {
                    int epNum = h.getEpisodeNumber() > 0 ? h.getEpisodeNumber() : WatchedManager.extractEpisodeNumber(clean);
                    String epLabel = epNum > 0 ? "Episodio " + epNum : "Episodio";
                    entryMap.put(clean, new WatchedHistoryManager.WatchedEntry(
                            h.getTitulo(), epLabel, h.getImagenUrl(), clean, h.getFuente(), h.getProgressMs(), h.getWatchedAt()
                    ));
                }
            }
        }

        List<WatchedHistoryManager.WatchedEntry> allEntries = new ArrayList<>(entryMap.values());
        Collections.sort(allEntries, (a, b) -> Long.compare(b.watchedAt, a.watchedAt));

        JSONArray arr = new JSONArray();
        for (WatchedHistoryManager.WatchedEntry item : allEntries) {
            JSONObject obj = new JSONObject();
            put(obj, "titulo", item.title);
            put(obj, "episodio", item.episode);
            put(obj, "imagenUrl", item.imageUrl);
            put(obj, "detailUrl", item.detailUrl);
            put(obj, "fuente", item.fuente);
            put(obj, "progressMs", item.progressMs);
            put(obj, "watchedAt", item.watchedAt);
            arr.put(obj);
        }

        context.getSharedPreferences(PREFS_WATCHED_HISTORY, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_WATCHED_HISTORY, arr.toString())
                .apply();
    }

    private static void restoreCompleted(Context context, List<WatchHistoryEntity> completed) {
        JSONArray arr = new JSONArray();
        if (completed != null) {
            for (WatchHistoryEntity item : completed) {
                if (item == null || isEmpty(item.getDetailUrl())) continue;
                JSONObject obj = new JSONObject();
                put(obj, "titulo", item.getTitulo());
                put(obj, "imagenUrl", item.getImagenUrl());
                put(obj, "detailUrl", item.getDetailUrl());
                put(obj, "episodio", "Completado");
                arr.put(obj);
            }
        }
        context.getSharedPreferences(PREFS_COMPLETED, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_COMPLETED, arr.toString())
                .apply();
    }

    private static void restoreContinueWatching(Context context,
                                                List<ContinueWatchingEntity> entries,
                                                List<WatchHistoryEntity> history,
                                                List<WatchedEpisodeEntity> watchedEpisodes) {
        Set<String> completedAnimeIds = new HashSet<>();
        if (history != null) {
            for (WatchHistoryEntity item : history) {
                if (item != null && item.isCompleted() && !isEmpty(item.getAnimeId())) {
                    completedAnimeIds.add(item.getAnimeId());
                }
            }
        }

        Set<String> watchedEpisodeUrls = collectWatchedEpisodeUrls(context, watchedEpisodes);

        // Leer SP existente para preservar entradas que Room aún no tiene (race condition)
        SharedPreferences cwPrefs = context.getSharedPreferences(PREFS_CONTINUE, Context.MODE_PRIVATE);
        String existingRaw = cwPrefs.getString(KEY_CONTINUE, "");
        Set<String> roomEpisodeUrls = new HashSet<>();
        Set<String> appendedEpisodeUrls = new HashSet<>();

        StringBuilder raw = new StringBuilder();
        if (entries != null && !entries.isEmpty()) {
            int start = Math.max(0, entries.size() - MAX_CONTINUE_ITEMS);
            for (int i = entries.size() - 1; i >= start; i--) {
                ContinueWatchingEntity item = entries.get(i);
                if (item == null || isEmpty(item.getEpisodeUrl())) continue;
                if (completedAnimeIds.contains(item.getAnimeId())) continue;
                String cleanEpUrl = WatchedManager.cleanUrl(item.getEpisodeUrl());
                if (cleanEpUrl.isEmpty()) continue;
                if (isWatchedEpisode(watchedEpisodeUrls, cleanEpUrl)) continue;
                roomEpisodeUrls.add(cleanEpUrl);
                String normalizedEpUrl = WatchedManager.normalize(cleanEpUrl);
                if (!appendedEpisodeUrls.add(normalizedEpUrl)) continue;
                if (raw.length() > 0) raw.append("||");
                String url = item.getEpisodeUrl();
                if (!isEmpty(item.getFuente())) {
                    url = url + "@@" + item.getFuente();
                }
                raw.append(safe(item.getTitulo())).append("|")
                        .append(episodeLabel(item.getEpisodeNumber())).append("|")
                        .append(safe(item.getImagenUrl())).append("|")
                        .append(url);
            }
        }
        // Merge: preservar entradas de SP que no están en Room (escrituras recientes no migradas)
        if (!existingRaw.isEmpty()) {
            for (String entry : existingRaw.split("\\|\\|")) {
                if (entry.trim().isEmpty()) continue;
                String[] parts = entry.split("\\|", 4);
                if (parts.length < 4) continue;
                String urlRaw = parts[3];
                String url = urlRaw.contains("@@") ? urlRaw.substring(0, urlRaw.indexOf("@@")) : urlRaw;
                String clean = WatchedManager.cleanUrl(url);
                if (clean.isEmpty() || roomEpisodeUrls.contains(clean)) continue;
                if (isWatchedEpisode(watchedEpisodeUrls, clean)) continue;
                String existingAnimeId = LocalPersistenceManager.normalizeUrlToId(WatchedManager.getAnimeBaseUrl(clean));
                if (!isEmpty(existingAnimeId) && completedAnimeIds.contains(existingAnimeId)) continue;
                String normalizedExistingUrl = WatchedManager.normalize(clean);
                if (!appendedEpisodeUrls.add(normalizedExistingUrl)) continue;
                if (raw.length() > 0) raw.append("||");
                raw.append(entry);
            }
        }
        cwPrefs.edit()
                .putString(KEY_CONTINUE, raw.toString())
                .apply();

        // Restaurar flags hasNewEpisode en SharedPreferences desde Room
        Set<String> newEpisodeUrls = new HashSet<>();
        if (entries != null) {
            for (ContinueWatchingEntity item : entries) {
                if (item == null || isEmpty(item.getEpisodeUrl())) continue;
                if (com.example.anime.tracking.WatchTrackingRepository.get(context).isNew(item.getTitulo(), item.getEpisodeUrl(), item.getProgressMs())) {
                    String clean = WatchedManager.cleanUrl(item.getEpisodeUrl());
                    if (!clean.isEmpty() && !isWatchedEpisode(watchedEpisodeUrls, clean)) {
                        newEpisodeUrls.add(clean);
                    }
                }
            }
        }
        context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_NEW_EPISODE_URLS,
                        newEpisodeUrls.isEmpty() ? "" : String.join("||", newEpisodeUrls))
                .apply();
    }

    private static void restoreWatchedEpisodes(Context context, List<WatchedEpisodeEntity> episodes) {
        Set<String> urls = new HashSet<>();
        Set<String> canonicalKeys = new HashSet<>();
        if (episodes != null) {
            for (WatchedEpisodeEntity episode : episodes) {
                if (episode == null || isEmpty(episode.getEpisodeUrl())) continue;
                String clean = WatchedManager.cleanUrl(episode.getEpisodeUrl());
                if (clean.isEmpty()) continue;
                urls.add(clean);
                urls.add(WatchedManager.normalize(clean));

                int epNum = episode.getEpisodeNumber() > 0
                        ? episode.getEpisodeNumber()
                        : WatchedManager.extractEpisodeNumber(clean);
                if (epNum > 0) {
                    canonicalKeys.addAll(WatchedManager.buildCanonicalKeysForEpisode(
                            episode.getAnimeTitle(), clean, epNum));
                }
            }
        }
        context.getSharedPreferences(PREFS_WATCHED_EPISODES, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY_WATCHED_URLS, urls)
                .putStringSet(KEY_WATCHED_CANONICAL, canonicalKeys)
                .putBoolean(KEY_BACKFILL_V2, !urls.isEmpty())
                .apply();
    }

    private static void restoreProgress(Context context,
        List<WatchHistoryEntity> history,
                                        List<ContinueWatchingEntity> continueWatching,
                                        List<WatchedEpisodeEntity> episodes) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_PROGRESS, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        if (history != null) {
            for (WatchHistoryEntity item : history) {
                putProgress(prefs, editor, item != null ? item.getDetailUrl() : null, item != null ? item.getProgressMs() : 0L);
                putProgress(prefs, editor, item != null ? item.getLastEpisodeUrl() : null, item != null ? item.getProgressMs() : 0L);
            }
        }
        if (continueWatching != null) {
            for (ContinueWatchingEntity item : continueWatching) {
                putProgress(prefs, editor, item != null ? item.getEpisodeUrl() : null, item != null ? item.getProgressMs() : 0L);
                putProgress(prefs, editor, item != null ? item.getDetailUrl() : null, item != null ? item.getProgressMs() : 0L);
            }
        }
        if (episodes != null) {
            for (WatchedEpisodeEntity item : episodes) {
                putProgress(prefs, editor, item != null ? item.getEpisodeUrl() : null, item != null ? item.getProgressMs() : 0L);
            }
        }
        editor.apply();
    }

    private static void putProgress(SharedPreferences prefs,
                                    SharedPreferences.Editor editor,
                                    String url,
                                    long progressMs) {
        if (editor == null || isEmpty(url) || progressMs <= 0L) return;
        String clean = WatchedManager.cleanUrl(url);
        if (clean.isEmpty()) return;
        editor.putLong(PREFIX_PROGRESS_MS + clean, progressMs);
        String identity = normalizeEpisodeIdentity(clean);
        if (!identity.isEmpty()) {
            editor.putLong(PREFIX_PROGRESS_MS + identity, progressMs);
        }
    }

    private static Set<String> collectWatchedEpisodeUrls(Context context,
                                                         List<WatchedEpisodeEntity> watchedEpisodes) {
        Set<String> watched = new HashSet<>();
        if (watchedEpisodes != null) {
            for (WatchedEpisodeEntity episode : watchedEpisodes) {
                if (episode == null || isEmpty(episode.getEpisodeUrl())) continue;
                String clean = WatchedManager.cleanUrl(episode.getEpisodeUrl());
                if (clean.isEmpty()) continue;
                watched.add(clean);
                watched.add(WatchedManager.normalize(clean));
            }
        }
        try {
            Set<String> existing = context.getSharedPreferences(PREFS_WATCHED_EPISODES, Context.MODE_PRIVATE)
                    .getStringSet(KEY_WATCHED_URLS, new HashSet<>());
            if (existing != null) {
                for (String url : existing) {
                    if (isEmpty(url)) continue;
                    String clean = WatchedManager.cleanUrl(url);
                    if (clean.isEmpty()) continue;
                    watched.add(clean);
                    watched.add(WatchedManager.normalize(clean));
                }
            }
        } catch (Exception ignored) {
        }
        return watched;
    }

    private static boolean isWatchedEpisode(Set<String> watchedEpisodeUrls, String cleanUrl) {
        if (watchedEpisodeUrls == null || isEmpty(cleanUrl)) return false;
        String normalized = WatchedManager.normalize(cleanUrl);
        return watchedEpisodeUrls.contains(cleanUrl)
                || watchedEpisodeUrls.contains(normalized);
    }


    private static String normalizeEpisodeIdentity(String url) {
        if (url == null) return "";
        String clean = url.trim();
        int queryIndex = clean.indexOf('?');
        if (queryIndex >= 0) clean = clean.substring(0, queryIndex);
        int hashIndex = clean.indexOf('#');
        if (hashIndex >= 0) clean = clean.substring(0, hashIndex);
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        return clean;
    }

    private static String episodeLabel(int episodeNumber) {
        return episodeNumber > 0 ? "Episodio " + episodeNumber : "";
    }

    private static void put(JSONObject obj, String key, String value) {
        try {
            obj.put(key, safe(value));
        } catch (Exception ignored) {}
    }

    private static void put(JSONObject obj, String key, long value) {
        try {
            obj.put(key, value);
        } catch (Exception ignored) {}
    }

    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
