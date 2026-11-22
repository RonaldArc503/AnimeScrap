package com.example.anime.home;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Trace;
import com.example.anime.ContinueWatchingManager;
import com.example.anime.DismissedContinueWatchingManager;
import com.example.anime.WatchedManager;
import com.example.anime.data.ContinueWatchingHistoryManager;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.models.AnimeItem;
import com.example.anime.tracking.WatchTrackingRepository;
import com.google.firebase.auth.FirebaseAuth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds detached Home cards off the UI thread. Rendering never rewrites playback progress. */
public final class HomeContinueWatchingRepository {
    public static final class Snapshot {
        public final List<AnimeItem> items;
        public final String uid;
        public final long prepareMs;
        Snapshot(List<AnimeItem> items, String uid, long prepareMs) {
            this.items = Collections.unmodifiableList(items);
            this.uid = uid;
            this.prepareMs = prepareMs;
        }
    }
    private final Context context;
    private final java.util.function.Supplier<List<ContinueWatchingEntity>> roomRows;

    public HomeContinueWatchingRepository(Context context) {
        this(context, () -> LocalPersistenceManager.getInstance(context).getContinueWatching());
    }

    HomeContinueWatchingRepository(Context context, java.util.function.Supplier<List<ContinueWatchingEntity>> roomRows) {
        this.context = context.getApplicationContext();
        this.roomRows = roomRows;
    }

    public Snapshot prepare() {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Home preparation requires a worker");
        long start = SystemClock.uptimeMillis();
        String uid = FirebaseAuth.getInstance().getUid();
        Trace.beginSection("Home.continue.prepare");
        try {
            LinkedHashMap<String, AnimeItem> selected = new LinkedHashMap<>();
            Map<String, AnimeItem> roomEpisodes = new HashMap<>();
            WatchTrackingRepository tracking = WatchTrackingRepository.get(context);
            // Complete the initial tracking read before resolving aliases and "New" badges.
            tracking.reload();
            // A worker reads fresh Room rows rather than the UI's potentially stale L1 projection.
            for (ContinueWatchingEntity entity : roomRows.get()) {
                if (entity == null) continue;
                String title = entity.getTitulo();
                String image = entity.getEffectiveImageUrl();
                if (empty(title) || empty(image) || "null".equalsIgnoreCase(image)
                        || "undefined".equalsIgnoreCase(image)) continue;
                String lower = title.trim().toLowerCase(java.util.Locale.ROOT);
                if (lower.equals("animeav1") || lower.equals("animev1") || lower.equals("jkanime") || lower.equals("latinoyt")) continue;
                String url = WatchedManager.cleanUrl(entity.getEpisodeUrl());
                if (url.isEmpty()) url = WatchedManager.cleanUrl(entity.getDetailUrl());
                int episode = entity.getEpisodeNumber() > 0 ? entity.getEpisodeNumber() : WatchedManager.extractEpisodeNumber(url);
                AnimeItem item = new AnimeItem(title, episode > 0 ? "Episodio " + episode : "", image, url, 0);
                item.setPreviewUrl(entity.getPreviewUrl());
                item.setPosterUrl(entity.getPosterUrl());
                item.setNewEpisodeDetectedAt(entity.getNewEpisodeDetectedAt());
                if (!empty(entity.getFuente())) item.setFuente(entity.getFuente());
                item.setProgressMs(entity.getProgressMs() > 0 ? entity.getProgressMs()
                        : ContinueWatchingManager.readSavedProgressMs(context, url));
                item.setDurationMs(entity.getDurationMs() > 0 ? entity.getDurationMs()
                        : ContinueWatchingManager.readSavedDurationMs(context, url));
                item.setLastWatchedAt(entity.getLastWatchedAt());
                item.setReplayStartedAt(entity.getReplayStartedAt());
                roomEpisodes.put(url, item);
                add(selected, item, tracking);
            }

            // Keep unmigrated legacy entries readable; migration and sync own persistence writes.
            String raw = context.getSharedPreferences(ContinueWatchingHistoryManager.PREFS_HISTORY, Context.MODE_PRIVATE)
                    .getString(ContinueWatchingHistoryManager.KEY_HISTORY, "");
            Set<String> seen = new HashSet<>();
            String[] entries = raw.split("\\|\\|");
            for (int index = entries.length - 1; index >= 0; index--) {
                String[] parts = entries[index].split("\\|", 4);
                if (parts.length < 4) continue;
                int separator = parts[3].indexOf("@@");
                String url = WatchedManager.cleanUrl(separator >= 0 ? parts[3].substring(0, separator) : parts[3]);
                if (url.isEmpty() || !seen.add(url)) continue;
                AnimeItem item = new AnimeItem(parts[0], parts[1], parts[2], url, 0);
                if (separator >= 0 && separator + 2 < parts[3].length()) item.setFuente(parts[3].substring(separator + 2));
                // The former renderer copied Room progress into preferences before reading legacy
                // entries. Preserve that precedence in memory, without writing during presentation.
                AnimeItem room = roomEpisodes.get(url);
                if (room != null && room.getReplayStartedAt() > 0L) continue;
                item.setProgressMs(room != null ? room.getProgressMs() : ContinueWatchingManager.readSavedProgressMs(context, url));
                item.setDurationMs(room != null ? room.getDurationMs() : ContinueWatchingManager.readSavedDurationMs(context, url));
                add(selected, item, tracking);
            }
            for (Map.Entry<String, AnimeItem> entry : selected.entrySet()) {
                AnimeItem item = entry.getValue();
                item.setLastWatchedAt(Math.max(item.getLastWatchedAt(), tracking.lastPlayedAtForIdentity(entry.getKey())));
            }
            List<AnimeItem> items = new ArrayList<>(selected.values());
            items.sort(ContinueWatchingSelection::compareActivity);
            return new Snapshot(items, uid, SystemClock.uptimeMillis() - start);
        } finally { Trace.endSection(); }
    }

    private void add(LinkedHashMap<String, AnimeItem> selected, AnimeItem item, WatchTrackingRepository tracking) {
        if (!ContinueWatchingHistoryManager.isValidContinueItem(item)) return;
        String url = item.getDetailUrl();
        if (WatchedManager.extractEpisodeNumber(url) <= 0
                || DismissedContinueWatchingManager.isDismissed(context, item.getTitulo(), url)
                || (item.getReplayStartedAt() <= 0L && WatchedManager.isWatched(context, url))) return;
        String identity = tracking.identity(item.getTitulo(), url);
        long detectedAt = tracking.detectedAtForIdentity(identity, WatchedManager.extractEpisodeNumber(url));
        if (detectedAt > 0) item.setNewEpisodeDetectedAt(detectedAt);
        item.setNewEpisode(item.getReplayStartedAt() <= 0L
                && tracking.isNewForIdentity(identity, item.getTitulo(), url, item.getProgressMs()));
        ContinueWatchingSelection.add(selected, identity.isEmpty() ? url : identity, item);
    }

    private static boolean empty(String value) { return value == null || value.trim().isEmpty(); }
}
