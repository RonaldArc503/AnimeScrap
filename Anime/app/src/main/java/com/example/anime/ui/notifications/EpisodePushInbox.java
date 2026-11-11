package com.example.anime.ui.notifications;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import com.example.anime.AnimeApp;
import com.example.anime.ContinueWatchingTracker;
import com.example.anime.WatchedManager;
import com.example.anime.data.local.AppDatabase;
import com.example.anime.data.local.entity.WatchTrackingEntity;
import com.example.anime.data.sync.SyncManager;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.tracking.WatchTrackingRepository;
import com.example.anime.tracking.WatchTrackingState;
import com.google.firebase.auth.FirebaseAuth;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONObject;

/** Durable, per-account observations from FCM. Independent from notification deduplication. */
public final class EpisodePushInbox {
    private static final long RETRY_DELAY_MS = 60_000L;
    private static final String SERIES_URL = "https://(?:jkanime\\.net/|animeav1\\.com/media/)[a-z0-9][a-z0-9-]*/?";
    private static final Map<String, Long> recentLookups = new HashMap<>();

    private EpisodePushInbox() { }

    static synchronized Set<String> record(Context app, String uid, JSONArray events) {
        SharedPreferences prefs = preferences(app);
        SharedPreferences.Editor edit = prefs.edit();
        Set<String> keys = new LinkedHashSet<>();
        long now = System.currentTimeMillis();
        String prefix = prefix(uid);
        for (int i = 0; i < Math.min(events.length(), 10); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null) continue;
            String id = event.optString("id");
            int episode = event.optInt("episode");
            String url = event.optString("url", "");
            if (!id.matches("[A-Za-z0-9_-]{1,180}") || episode < 1 || episode > 10000
                    || url.length() > 520 || url.contains("|")) continue;
            String key = id + "#ep_" + episode;
            String storageKey = prefix + key;
            String existing = prefs.getString(storageKey, "");
            if (existing.isEmpty()) edit.putString(storageKey, now + "|" + url);
            else if (existing.endsWith("|") && !url.isEmpty()) edit.putString(storageKey, existing + url);
            keys.add(key);
        }
        if (!keys.isEmpty() && !edit.commit()) return java.util.Collections.emptySet();
        return keys;
    }

    /** Called on Home's local worker, immediately before reading Continue Watching. */
    public static void applyPending(Context app) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;
        Map<String, Batch> batches = new LinkedHashMap<>();
        Map<String, String> expired = new HashMap<>();
        String prefix = prefix(uid);
        long now = System.currentTimeMillis();
        for (Map.Entry<String, ?> entry : preferences(app).getAll().entrySet()) {
            String key = entry.getKey();
            if (!key.startsWith(prefix) || !(entry.getValue() instanceof String)) continue;
            String stored = (String) entry.getValue();
            try {
                int separator = stored.indexOf('|');
                long at = Long.parseLong(stored.substring(0, separator));
                if (at > now || now - at >= WatchTrackingState.BADGE_TTL_MS) {
                    expired.put(key, stored);
                    continue;
                }
                int epSuffix = key.lastIndexOf("#ep_");
                String id = key.substring(prefix.length(), epSuffix);
                int episode = Integer.parseInt(key.substring(epSuffix + 4));
                Batch batch = batches.computeIfAbsent(id, ignored -> new Batch());
                batch.urls.put(episode, stored.substring(separator + 1));
                batch.entries.put(key, stored);
                batch.detectedAt = Math.min(batch.detectedAt, at);
            } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
                expired.put(key, stored);
            }
        }
        remove(app, expired);
        if (batches.isEmpty()) return;
        if (ContinueWatchingTracker.deferDuringPlayback("push.inbox",
                () -> SyncManager.getInstance(app).notifySyncComplete())) return;
        WatchTrackingRepository tracking = WatchTrackingRepository.get(app);
        for (Map.Entry<String, Batch> entry : batches.entrySet()) {
            if (!uid.equals(FirebaseAuth.getInstance().getUid()) || ContinueWatchingTracker.isPlaybackSessionActive()) return;
            Batch batch = entry.getValue();
            if (tracking.applyPublishedEpisodes(uid, entry.getKey(), batch.urls, batch.detectedAt)) {
                remove(app, batch.entries);
            } else {
                resolveFromDetail(app, uid, entry.getKey(), batch);
            }
        }
    }

    private static void resolveFromDetail(Context app, String uid, String id, Batch batch) {
        ConnectivityManager network = app.getSystemService(ConnectivityManager.class);
        if (network == null || network.getActiveNetwork() == null) return;
        String key = prefix(uid) + id;
        synchronized (recentLookups) {
            long now = SystemClock.elapsedRealtime();
            recentLookups.values().removeIf(at -> now - at >= RETRY_DELAY_MS);
            if (recentLookups.putIfAbsent(key, now) != null) return;
        }
        AnimeApp.APP_IO.execute(() -> {
            try {
                WatchTrackingEntity row = AppDatabase.getInstance(app).watchTrackingDao().get(id);
                if (row == null) return;
                WatchTrackingRepository tracking = WatchTrackingRepository.get(app);
                WatchTrackingState state = WatchTrackingRepository.decode(row.stateJson);
                Set<Integer> seen = tracking.watched(row.title, row.detailUrl, state);
                if (seen.isEmpty()) return;
                int firstPending = java.util.Collections.max(seen) + 1;
                Set<String> aliases = new LinkedHashSet<>();
                aliases.add(row.detailUrl);
                aliases.addAll(state.sources.values());
                Map<Integer, String> observed = new TreeMap<>(batch.urls);
                for (String url : aliases) {
                    if (!uid.equals(FirebaseAuth.getInstance().getUid()) || ContinueWatchingTracker.isPlaybackSessionActive()) return;
                    if (url == null || !url.matches(SERIES_URL)) continue;
                    AnimeDetail detail = ContinueWatchingTracker.fetchAnimeDetail(app, url, WatchTrackingRepository.source(url));
                    if (detail == null || detail.getSeasons() == null) continue;
                    String baseUrl = WatchedManager.getAnimeBaseUrl(url);
                    for (Season season : detail.getSeasons()) {
                        if (season == null || season.getEpisodes() == null) continue;
                        for (Episode episode : season.getEpisodes()) {
                            if (episode == null) continue;
                            String episodeUrl = WatchedManager.cleanUrl(episode.getDetailUrl());
                            int number = WatchedManager.extractEpisodeNumber(episodeUrl);
                            if (number >= firstPending && number <= batch.urls.lastKey()
                                    && baseUrl.equals(WatchedManager.getAnimeBaseUrl(episodeUrl))) {
                                observed.put(number, episodeUrl);
                            }
                        }
                    }
                    if (tracking.applyPublishedEpisodes(uid, id, observed, batch.detectedAt)) {
                        remove(app, batch.entries);
                        return;
                    }
                }
            } catch (RuntimeException error) {
                Log.w("EpisodePush", "Targeted detail lookup remains pending", error);
            }
        });
    }

    private static synchronized void remove(Context app, Map<String, String> applied) {
        if (applied.isEmpty()) return;
        SharedPreferences prefs = preferences(app);
        SharedPreferences.Editor edit = prefs.edit();
        applied.forEach((key, value) -> {
            if (value.equals(prefs.getString(key, ""))) edit.remove(key);
        });
        edit.commit();
    }

    private static SharedPreferences preferences(Context app) {
        return app.getSharedPreferences("episode_push_inbox", Context.MODE_PRIVATE);
    }

    private static String prefix(String uid) {
        return Uri.encode(uid) + "|";
    }

    private static final class Batch {
        final TreeMap<Integer, String> urls = new TreeMap<>();
        final Map<String, String> entries = new HashMap<>();
        long detectedAt = Long.MAX_VALUE;
    }
}
