package com.example.anime.tracking;

import android.content.Context;
import android.os.Looper;
import androidx.annotation.Nullable;
import com.example.anime.ContinueWatchingManager;
import com.example.anime.CompletedManager;
import com.example.anime.DismissedContinueWatchingManager;
import com.example.anime.WatchedManager;
import com.example.anime.data.ContinueWatchingHistoryManager;
import com.example.anime.data.local.AppDatabase;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.WatchTrackingEntity;
import com.example.anime.data.sync.SyncEngine;
import com.example.anime.data.sync.SyncOperation;
import com.example.anime.database.entities.CachedAnimeDetail;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.GsonInstance;
import com.google.firebase.auth.FirebaseAuth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Room owns tracking. All mutations run off the UI thread and serialize with Room transactions. */
public final class WatchTrackingRepository {
    private static final Pattern PUSH_EPISODE_URL = Pattern.compile(
            "https://(?:jkanime\\.net/|animeav1\\.com/media/)[a-z0-9][a-z0-9-]*/[0-9]{1,12}/?");
    private static volatile WatchTrackingRepository instance;
    private final Context context;
    private final AppDatabase db;
    private volatile Map<String, WatchTrackingSnapshot> cache = new ConcurrentHashMap<>();
    private final Object cacheLock = new Object();
    private long cacheRevision;

    private WatchTrackingRepository(Context context) {
        this.context = context.getApplicationContext();
        db = AppDatabase.getInstance(context);
        LocalPersistenceManager.getInstance(context).executeAsync(this::reload);
    }
    public static WatchTrackingRepository get(Context context) {
        if (instance == null) synchronized (WatchTrackingRepository.class) {
            if (instance == null) instance = new WatchTrackingRepository(context);
        }
        return instance;
    }
    public void reload() {
        long revision;
        synchronized (cacheLock) { revision = cacheRevision; }
        Map<String, WatchTrackingSnapshot> refreshed = new ConcurrentHashMap<>();
        for (WatchTrackingEntity entity : db.watchTrackingDao().getAll()) {
            if (entity != null && entity.animeId != null && !entity.animeId.isEmpty()) {
                refreshed.put(entity.animeId, new WatchTrackingSnapshot(entity));
            }
        }
        synchronized (cacheLock) {
            // Do not hide all badges during decoding or overwrite a newer save/reset.
            if (revision != cacheRevision) return;
            cache = refreshed;
            cacheRevision++;
        }
    }
    private void cacheRow(WatchTrackingEntity row) {
        WatchTrackingSnapshot snapshot = new WatchTrackingSnapshot(row);
        synchronized (cacheLock) {
            cache.put(row.animeId, snapshot);
            cacheRevision++;
        }
    }
    public void clear() {
        try {
            db.watchTrackingDao().clear();
        } catch (Exception ignored) { }
        synchronized (cacheLock) {
            cache = new ConcurrentHashMap<>();
            cacheRevision++;
        }
    }
    public List<WatchTrackingEntity> all() {
        if (Looper.myLooper() != Looper.getMainLooper()) reload();
        List<WatchTrackingEntity> rows = new ArrayList<>();
        for (WatchTrackingSnapshot snapshot : cache.values()) rows.add(snapshot.row);
        return rows;
    }
    public String identity(String title, String url) {
        if (url == null && title == null) return "";
        String base = url != null ? WatchedManager.getAnimeBaseUrl(url) : "";
        for (WatchTrackingSnapshot snapshot : cache.values()) {
            WatchTrackingEntity row = snapshot.row;
            if (snapshot.hasSource(base)
                    || CanonicalAnimeUtil.isSameTrackedAnime(row.title, row.detailUrl, title, url)) {
                if (row.animeId != null && !row.animeId.isEmpty()) return row.animeId;
            }
        }
        String id = CanonicalAnimeUtil.getCanonicalAnimeId(title, url);
        return id != null ? id : "";
    }
    public WatchTrackingState state(String id) {
        if (id == null || id.isEmpty()) return new WatchTrackingState();
        WatchTrackingSnapshot snapshot = cache.get(id);
        // Callers of state() can mutate their copy without changing Home's read projection.
        return decode(snapshot == null ? null : snapshot.stateJson);
    }
    public String json(String id) {
        if (id == null || id.isEmpty()) return null;
        try {
            WatchTrackingEntity row = db.watchTrackingDao().get(id);
            return row == null ? null : row.stateJson;
        } catch (Exception ignored) {
            return null;
        }
    }
    public static WatchTrackingState decode(String json) {
        try {
            if (json != null && !json.trim().isEmpty()) {
                WatchTrackingState result = GsonInstance.getInstance().fromJson(json, WatchTrackingState.class);
                if (result != null) {
                    result.sanitize();
                    return result;
                }
            }
        } catch (Exception ignored) { }
        WatchTrackingState fallback = new WatchTrackingState();
        fallback.sanitize();
        return fallback;
    }
    private WatchTrackingEntity row(String id, String title, String poster, String url, String source) {
        WatchTrackingEntity row = (id == null || id.isEmpty()) ? null : db.watchTrackingDao().get(id);
        if (row == null) {
            row = new WatchTrackingEntity();
            row.animeId = (id != null && !id.isEmpty()) ? id : CanonicalAnimeUtil.getCanonicalAnimeId(title, url);
            if (row.animeId == null) row.animeId = "";
        }
        if (title != null && !title.isEmpty()) row.title = title;
        if (poster != null && !poster.isEmpty()) row.poster = poster;
        if (row.detailUrl == null || row.detailUrl.isEmpty()) row.detailUrl = WatchedManager.getAnimeBaseUrl(url);
        if (row.source == null || row.source.isEmpty()) row.source = source == null ? source(url) : source;
        return row;
    }
    private void save(WatchTrackingEntity row, WatchTrackingState state) {
        if (row == null || row.animeId == null || row.animeId.isEmpty()) return;
        if (state == null) state = new WatchTrackingState();
        String json = GsonInstance.getInstance().toJson(state);
        if (json.equals(row.stateJson)) {
            cacheRow(row);
            return;
        }
        row.stateJson = json;
        row.updatedAt = System.currentTimeMillis();
        db.watchTrackingDao().save(row);
        cacheRow(row);
        // Keep episode events when the continue card is removed, using the existing history document.
        try {
            if (db.watchHistoryDao().getById(row.animeId) != null)
                SyncEngine.getInstance(context).enqueueOperation(new SyncOperation(
                        SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET, row.animeId, null, 0));
        } catch (Exception ignored) { }
    }
    /** Reports tracking changes even when cloud playback progress loses the conflict resolution. */
    public boolean mergeCloud(String id, String title, String poster, String url, String source, String json) {
        if (id == null || id.isEmpty() || json == null || json.isEmpty()) return false;
        try {
            return db.runInTransaction(() -> {
                WatchTrackingEntity row = row(id, title, poster, url, source);
                String before = row.stateJson;
                WatchTrackingState state = decode(row.stateJson);
                state.merge(decode(json));
                save(row, state);
                return !java.util.Objects.equals(before, row.stateJson);
            });
        } catch (Exception e) {
            android.util.Log.e("WatchTrackingRepository", "Error merging cloud tracking", e);
            return false;
        }
    }
    public void link(String title, String poster, String url, String source) {
        String id = identity(title, url);
        if (id == null || id.isEmpty()) return;
        try {
            db.runInTransaction(() -> {
                WatchTrackingEntity row = row(id, title, poster, url, source);
                WatchTrackingState state = decode(row.stateJson);
                state.sources.put(source, WatchedManager.getAnimeBaseUrl(url));
                if (state.preferredSource.isEmpty()) state.preferredSource = source;
                save(row, state);
            });
        } catch (Exception e) {
            android.util.Log.e("WatchTrackingRepository", "Error linking tracking", e);
        }
    }
    public void playback(String title, String poster, String url, String source, long progress, boolean watched, long at) {
        if (url == null || url.isEmpty()) return;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            LocalPersistenceManager.getInstance(context).executeAsync(() -> playback(title, poster, url, source, progress, watched, at));
            return;
        }
        String id = identity(title, url);
        if (id == null || id.isEmpty()) return;
        try {
            db.runInTransaction(() -> {
                WatchTrackingEntity row = row(id, title, poster, url, source);
                WatchTrackingState state = decode(row.stateJson);
                String actualSource = source(url);
                state.sources.put(actualSource, WatchedManager.getAnimeBaseUrl(url));
                state.preferredSource = actualSource;
                state.lastPlayedAt = Math.max(state.lastPlayedAt, at);
                if (watched || progress >= WatchTrackingState.MEANINGFUL_PROGRESS_MS)
                    state.consume(WatchedManager.extractEpisodeNumber(url), at);
                save(row, state);
            });
        } catch (Exception e) {
            android.util.Log.e("WatchTrackingRepository", "Error recording playback tracking", e);
        }
    }
    public Set<Integer> watched(String title, String url, WatchTrackingState state) {
        Set<Integer> result = new TreeSet<>();
        Set<String> ids = new TreeSet<>();
        String id1 = CanonicalAnimeUtil.getCanonicalAnimeId(title, url);
        if (id1 != null && !id1.isEmpty()) ids.add(id1);
        String id2 = CanonicalAnimeUtil.getCanonicalAnimeId(null, url);
        if (id2 != null && !id2.isEmpty()) ids.add(id2);
        if (state != null && state.sources != null) {
            for (String alias : state.sources.values()) {
                if (alias != null && !alias.isEmpty()) {
                    String aliasId = CanonicalAnimeUtil.getCanonicalAnimeId(null, alias);
                    if (aliasId != null && !aliasId.isEmpty()) ids.add(aliasId);
                }
            }
        }
        for (String key : WatchedManager.getCanonicalWatchedKeys(context)) {
            if (key == null) continue;
            int separator = key.lastIndexOf("#ep_");
            if (separator > 0 && ids.contains(key.substring(0, separator))) {
                try { result.add(Integer.parseInt(key.substring(separator + 4))); } catch (NumberFormatException ignored) { }
            }
        }
        for (String watchedUrl : WatchedManager.getWatchedUrls(context)) {
            if (watchedUrl == null || watchedUrl.isEmpty()) continue;
            if (CanonicalAnimeUtil.isSameTrackedAnime(title, url, null, watchedUrl)
                    || (state != null && state.sources != null && state.sources.containsValue(WatchedManager.getAnimeBaseUrl(watchedUrl))))
                result.add(WatchedManager.extractEpisodeNumber(watchedUrl));
        }
        result.remove(0);
        return result;
    }
    public boolean isNew(String title, String url, long progress) {
        if (url == null || url.isEmpty()) return false;
        return isNewForIdentity(identity(title, url), title, url, progress);
    }

    /** Reuses the identity already resolved while composing Home's card. */
    public boolean isNewForIdentity(String id, String title, String url, long progress) {
        if (id == null || url == null || url.isEmpty()) return false;
        WatchTrackingSnapshot snapshot = cache.get(id);
        return snapshot != null && snapshot.isNew(WatchedManager.extractEpisodeNumber(url), progress,
                WatchedManager.isWatched(context, url, title), System.currentTimeMillis());
    }

    /** The original event survives badge consumption, expiry, and older cloud card formats. */
    public long detectedAtForIdentity(String id, int episode) {
        WatchTrackingSnapshot snapshot = cache.get(id);
        return snapshot == null ? 0L : snapshot.detectedAt(episode);
    }

    public long lastPlayedAtForIdentity(String id) {
        WatchTrackingSnapshot snapshot = cache.get(id);
        return snapshot == null ? 0L : snapshot.lastPlayedAt();
    }

    /** Fresh details and verified pending episodes use this same transition, never announced totals. */
    @Nullable public AnimeItem reconcile(String title, String poster, String url, String source,
                                         AnimeDetail detail, long observedAt, boolean pending) {
        String id = identity(title, url);
        if (id == null || id.isEmpty()) return null;
        final AnimeItem[] chosen = { null };
        try {
            db.runInTransaction(() -> {
                WatchTrackingEntity row = row(id, title, poster, url, source);
                WatchTrackingState state = decode(row.stateJson);
                state.sources.put(source, WatchedManager.getAnimeBaseUrl(url));
                if (state.preferredSource.isEmpty()) state.preferredSource = source;
                if (detail != null && !detail.getStatusText().isEmpty()) state.finished = detail.isFinalizado();
                Set<Integer> seen = watched(title, url, state);
                Set<Integer> incoming = new TreeSet<>();
                if (detail != null && detail.getSeasons() != null) for (Season season : detail.getSeasons()) {
                    if (season == null || season.getEpisodes() == null) continue;
                    for (Episode episode : season.getEpisodes()) {
                        if (episode == null) continue;
                        int ep = WatchedManager.extractEpisodeNumber(episode.getDetailUrl());
                        if (ep <= 0) continue;
                        incoming.add(ep);
                        state.episodeUrls.computeIfAbsent(source, ignored -> new java.util.TreeMap<>()).put(ep, episode.getDetailUrl());
                    }
                }
                long lastCheck = (state.checkedAt != null && state.checkedAt.containsKey(source) && state.checkedAt.get(source) != null) ? state.checkedAt.get(source) : 0L;
                if (observedAt < lastCheck) return;
                int baseline = WatchedManager.getLastKnownEpisodeCount(context, url);
                state.observe(source, incoming, seen, baseline, observedAt, pending);
                for (int ep : seen) state.consume(ep, observedAt);
                chosen[0] = selectContinueItem(row, state, seen, title, url, detail);
                save(row, state);
            });
        } catch (Exception e) {
            android.util.Log.e("WatchTrackingRepository", "Error reconciling tracking", e);
        }
        return chosen[0];
    }

    /** Applies a verified batch without refreshing the provider's full-list TTL. */
    @Nullable public List<AnimeItem> applyPublishedEpisodes(String uid, String id, Map<Integer, String> reported, long detectedAt) {
        try {
            return db.runInTransaction(() -> {
                if (!uid.equals(FirebaseAuth.getInstance().getUid())) return null;
                WatchTrackingEntity row = db.watchTrackingDao().get(id);
                if (row == null) return null;
                if (CompletedManager.isCompleted(context, row.detailUrl)
                        || DismissedContinueWatchingManager.isDismissed(context, row.title, row.detailUrl)) return new ArrayList<>();
                WatchTrackingState state = decode(row.stateJson);
                Set<Integer> seen = watched(row.title, row.detailUrl, state);
                if (seen.isEmpty()) return null;
                int lastWatched = java.util.Collections.max(seen);
                int baseline = Math.max(lastWatched, WatchedManager.getLastKnownEpisodeCount(context, row.detailUrl));
                Map<Integer, String> confirmed = new TreeMap<>();
                for (Map.Entry<Integer, String> event : reported.entrySet()) {
                    int episode = event.getKey();
                    if (seen.contains(episode)) continue;
                    String url = confirmedUrl(row, state, episode, event.getValue());
                    if (url == null) return null;
                    confirmed.put(episode, url);
                }
                if (confirmed.isEmpty()) return new ArrayList<>();
                if (!state.observePublished(confirmed.keySet(), seen, baseline, detectedAt)) return null;
                List<AnimeItem> published = new ArrayList<>();
                String poster = row.poster;
                if (poster == null || poster.isEmpty() || "null".equalsIgnoreCase(poster)) {
                    CachedAnimeDetail cached = CacheRepository.getInstance(context).peekAnimeDetail(row.detailUrl);
                    if (cached != null) poster = cached.posterUrl;
                }
                for (Map.Entry<Integer, String> episode : confirmed.entrySet()) {
                    String url = episode.getValue();
                    state.episodeUrls.computeIfAbsent(source(url), ignored -> new TreeMap<>()).put(episode.getKey(), url);
                    AnimeItem release = new AnimeItem(row.title, "Episodio " + episode.getKey(), poster, url, 0);
                    release.setFuente(source(url));
                    release.setAnimePosterUrl(poster);
                    release.setNewEpisodeDetectedAt(detectedAt);
                    if (!ContinueWatchingHistoryManager.isValidContinueItem(release)) return null;
                    published.add(release);
                }
                AnimeItem item = selectContinueItem(row, state, seen, row.title, row.detailUrl, null);
                boolean saveCard = item != null && item.getProgressMs() < WatchTrackingState.MEANINGFUL_PROGRESS_MS
                        && WatchedManager.extractEpisodeNumber(item.getDetailUrl()) == lastWatched + 1
                        && confirmed.containsKey(lastWatched + 1);
                if (saveCard && !ContinueWatchingHistoryManager.isValidContinueItem(item)) {
                    CachedAnimeDetail cached = CacheRepository.getInstance(context).peekAnimeDetail(row.detailUrl);
                    if (cached == null || cached.posterUrl == null) return null;
                    item.setImagenUrl(cached.posterUrl);
                    item.setAnimePosterUrl(cached.posterUrl);
                    if (!ContinueWatchingHistoryManager.isValidContinueItem(item)) return null;
                }
                if (!uid.equals(FirebaseAuth.getInstance().getUid())) return null;
                save(row, state);
                if (saveCard) {
                    ContinueWatchingEntity existing = db.continueWatchingDao().getById(id);
                    boolean alreadyProjected = existing != null
                            && WatchedManager.normalize(existing.getEpisodeUrl()).equals(WatchedManager.normalize(item.getDetailUrl()))
                            && existing.isHasNewEpisode() == item.isNewEpisode()
                            && existing.getNewEpisodeDetectedAt() == item.getNewEpisodeDetectedAt()
                            && !existing.getEffectiveImageUrl().isEmpty();
                    if (!alreadyProjected && !ContinueWatchingHistoryManager.saveContinueWatchingInRoom(context, id, item)) {
                        throw new IllegalStateException("Unable to persist published episode");
                    }
                }
                return published;
            });
        } catch (RuntimeException error) {
            android.util.Log.w("WatchTrackingRepository", "Published episodes remain pending", error);
            reload();
            return null;
        }
    }

    @Nullable private String confirmedUrl(WatchTrackingEntity row, WatchTrackingState state, int episode, String url) {
        if (isTrackedEpisodeUrl(row, state, episode, url)) return url;
        for (Map<Integer, String> urls : state.episodeUrls.values()) {
            String knownUrl = urls.get(episode);
            if (isTrackedEpisodeUrl(row, state, episode, knownUrl)) return knownUrl;
        }
        return null;
    }

    private boolean isTrackedEpisodeUrl(WatchTrackingEntity row, WatchTrackingState state, int episode, String url) {
        if (url == null || !PUSH_EPISODE_URL.matcher(url).matches()
                || WatchedManager.extractEpisodeNumber(url) != episode) return false;
        String base = WatchedManager.getAnimeBaseUrl(url);
        return base.equals(WatchedManager.getAnimeBaseUrl(row.detailUrl))
                || base.equals(WatchedManager.getAnimeBaseUrl(state.sources.get(source(url))));
    }

    @Nullable private AnimeItem selectContinueItem(WatchTrackingEntity row, WatchTrackingState state,
                                                  Set<Integer> seen, String title, String url, @Nullable AnimeDetail detail) {
        // Never displace a partially watched episode when a later release appears.
        ContinueWatchingEntity partial = null;
        for (ContinueWatchingEntity cw : LocalPersistenceManager.getInstance(context).getContinueWatching()) {
            if (cw != null && CanonicalAnimeUtil.isSameTrackedAnime(title, url, cw.getTitulo(), cw.getEpisodeUrl())
                    && cw.getProgressMs() >= WatchTrackingState.MEANINGFUL_PROGRESS_MS
                    && !seen.contains(cw.getEpisodeNumber())
                    && (partial == null || cw.getLastWatchedAt() > partial.getLastWatchedAt())) partial = cw;
        }
        int candidate = state.selectContinueEpisode(seen, partial == null ? 0 : partial.getEpisodeNumber());
        if (candidate > 0 && !seen.isEmpty() && !CompletedManager.isCompleted(context, url)
                && !DismissedContinueWatchingManager.isDismissed(context, title, url)) {
            String selectedUrl = partial == null ? null : partial.getEpisodeUrl();
            String selectedSource = partial == null ? state.preferredSource : partial.getFuente();
            if (selectedUrl == null) {
                Map<Integer, String> preferred = state.episodeUrls.get(selectedSource);
                if (preferred != null) selectedUrl = preferred.get(candidate);
                if (selectedUrl == null) for (Map.Entry<String, Map<Integer, String>> entry : state.episodeUrls.entrySet())
                    if (entry.getValue() != null && entry.getValue().containsKey(candidate)) { selectedSource = entry.getKey(); selectedUrl = entry.getValue().get(candidate); break; }
            }
            if (selectedUrl != null) {
                AnimeItem item = new AnimeItem(row.title, "Episodio " + candidate, row.poster, selectedUrl, 0);
                item.setFuente(selectedSource);
                item.setAnimePosterUrl(row.poster);
                if (partial != null && partial.getPreviewUrl() != null && !partial.getPreviewUrl().isEmpty()) {
                    item.setEpisodeThumbnailUrl(partial.getPreviewUrl());
                }
                if (detail != null && detail.getSeasons() != null) {
                    for (Season s : detail.getSeasons()) {
                        if (s != null && s.getEpisodes() != null) {
                            for (Episode epObj : s.getEpisodes()) {
                                if (epObj != null && epObj.getEpisodeNumberInt() == candidate) {
                                    if (epObj.getThumbnail() != null && !epObj.getThumbnail().isEmpty()) {
                                        item.setEpisodeThumbnailUrl(epObj.getThumbnail());
                                    }
                                    break;
                                }
                            }
                        }
                    }
                }
                item.setLastWatchedAt(state.lastPlayedAt);
                if (partial != null) { item.setProgressMs(partial.getProgressMs()); item.setDurationMs(partial.getDurationMs()); }
                boolean isNew = state.isNew(candidate, item.getProgressMs(), false, System.currentTimeMillis());
                item.setNewEpisode(isNew);
                WatchTrackingState.Novelty event = state.novelty.get(candidate);
                if (event != null) item.setNewEpisodeDetectedAt(event.detectedAt);
                return item;
            }
        }
        return null;
    }

    public static String source(String url) {
        if (url != null && url.contains("animeav1.com")) return "animeav1";
        if (url != null && url.contains("animev1.com")) return "animev1";
        if (url != null && url.contains("latinoyt.com")) return "latinoyt";
        return "jkanime";
    }
}
