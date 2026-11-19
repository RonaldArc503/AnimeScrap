package com.example.anime.ui.notifications;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.util.Log;
import com.example.anime.ContinueWatchingTracker;
import com.example.anime.WatchedManager;
import com.example.anime.data.local.AppDatabase;
import com.example.anime.data.local.entity.WatchTrackingEntity;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.tracking.WatchTrackingRepository;
import com.example.anime.tracking.WatchTrackingState;
import com.google.firebase.auth.FirebaseAuth;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

/** Durable, per-account observations from FCM. Independent from notification deduplication. */
public final class EpisodePushInbox {
    private static final String SERIES_URL = "https://(?:jkanime\\.net/|animeav1\\.com/media/)[a-z0-9][a-z0-9-]*/?";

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

    /** Home only applies local observations; durable work owns network recovery. */
    public static void applyPending(Context app) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;
        if (!applyPending(app, uid, false, () -> false)) EpisodePushWorker.schedule(app, uid);
    }

    static boolean applyPending(Context app, String uid, boolean networkAllowed, BooleanSupplier stopped) {
        if (!uid.equals(FirebaseAuth.getInstance().getUid())) return true;
        WatchTrackingRepository tracking = WatchTrackingRepository.get(app);
        return drain(app, uid, new Delivery() {
            @Override public boolean active() {
                return !stopped.getAsBoolean() && uid.equals(FirebaseAuth.getInstance().getUid())
                        && !ContinueWatchingTracker.deferDuringPlayback("push.inbox", () -> EpisodePushWorker.schedule(app, uid));
            }
            @Override public List<AnimeItem> prepare(String id, Batch batch) {
                List<AnimeItem> applied = tracking.applyPublishedEpisodes(uid, id, batch.urls, batch.detectedAt);
                return applied == null && networkAllowed ? resolveFromDetail(app, uid, id, batch, stopped) : applied;
            }
            @Override public boolean publish(List<AnimeItem> items) {
                return EpisodeNotificationStore.publishItems(app, items);
            }
        });
    }

    interface Delivery {
        boolean active();
        List<AnimeItem> prepare(String id, Batch batch);
        boolean publish(List<AnimeItem> items);
    }

    static boolean drain(Context app, String uid, Delivery delivery) {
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
        if (batches.isEmpty()) return true;
        boolean complete = true;
        for (Map.Entry<String, Batch> entry : batches.entrySet()) {
            if (!delivery.active()) return false;
            Batch batch = entry.getValue();
            List<AnimeItem> applied = delivery.prepare(entry.getKey(), batch);
            if (applied == null) {
                complete = false;
                continue;
            }
            if (!delivery.active()) return false;
            if (!applied.isEmpty() && !delivery.publish(applied)) {
                complete = false;
                continue;
            }
            if (!remove(app, batch.entries)) complete = false;
        }
        return complete;
    }

    private static List<AnimeItem> resolveFromDetail(Context app, String uid, String id, Batch batch, BooleanSupplier stopped) {
        ConnectivityManager network = app.getSystemService(ConnectivityManager.class);
        if (network == null || network.getActiveNetwork() == null) return null;
        try {
            WatchTrackingEntity row = AppDatabase.getInstance(app).watchTrackingDao().get(id);
            if (row == null) return null;
            WatchTrackingRepository tracking = WatchTrackingRepository.get(app);
            WatchTrackingState state = WatchTrackingRepository.decode(row.stateJson);
            Set<Integer> seen = tracking.watched(row.title, row.detailUrl, state);
            if (seen.isEmpty()) return null;
            int firstPending = java.util.Collections.max(seen) + 1;
            Set<String> aliases = new LinkedHashSet<>();
            aliases.add(row.detailUrl);
            aliases.addAll(state.sources.values());
            Map<Integer, String> observed = new TreeMap<>(batch.urls);
            for (String url : aliases) {
                if (stopped.getAsBoolean() || !uid.equals(FirebaseAuth.getInstance().getUid())
                        || ContinueWatchingTracker.isPlaybackSessionActive()) return null;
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
                List<AnimeItem> applied = tracking.applyPublishedEpisodes(uid, id, observed, batch.detectedAt);
                if (applied != null) return applied;
            }
        } catch (RuntimeException error) {
            Log.w("EpisodePush", "Targeted detail lookup remains pending", error);
        }
        return null;
    }

    private static synchronized boolean remove(Context app, Map<String, String> applied) {
        if (applied.isEmpty()) return true;
        SharedPreferences prefs = preferences(app);
        SharedPreferences.Editor edit = prefs.edit();
        applied.forEach((key, value) -> {
            if (value.equals(prefs.getString(key, ""))) edit.remove(key);
        });
        return edit.commit();
    }

    private static SharedPreferences preferences(Context app) {
        return app.getSharedPreferences("episode_push_inbox", Context.MODE_PRIVATE);
    }

    private static String prefix(String uid) {
        return Uri.encode(uid) + "|";
    }

    static final class Batch {
        final TreeMap<Integer, String> urls = new TreeMap<>();
        final Map<String, String> entries = new HashMap<>();
        long detectedAt = Long.MAX_VALUE;
    }
}
