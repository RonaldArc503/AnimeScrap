package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.Nullable;
import com.example.anime.auth.LocalAccountData;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchTrackingEntity;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.tracking.WatchTrackingRepository;
import com.example.anime.tracking.WatchTrackingState;
import com.example.anime.utils.BroadcastScheduleResolver;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.GsonInstance;
import com.example.anime.utils.NextEpisodeValidator;
import com.example.anime.repository.CacheRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Single serialized tracker for details, recent releases and verified pending episodes. */
public final class ContinueWatchingTracker {
    private static final String TAG = "ContinueWatchingTracker";
    public static final long GLOBAL_SYNC_TTL_MS = 15 * 60 * 1000L;
    public static final long PER_ANIME_TTL_MS = GLOBAL_SYNC_TTL_MS;
    public static final int MAX_FOLLOWED_ANIMES_TO_SCAN = 20;
    public static final long MAX_HISTORY_SCAN_AGE_MS = 45L * 24 * 60 * 60 * 1000L;
    private static final long RECOVERY_TTL_MS = 6L * 60 * 60 * 1000L;
    private static volatile long lastGlobalSyncMs;
    private static final AtomicBoolean isSyncRunning = new AtomicBoolean(false);
    private static volatile int playbackSessions;
    private static volatile String lastSummary = "";
    private static final Object RUN_LOCK = new Object();
    private static final List<Runnable> callbacks = new ArrayList<>();
    private static boolean forcePending;
    private static Context pendingContext;
    private static boolean pendingForce;
    private static final Map<String, Runnable> deferredWork = new LinkedHashMap<>();
    private static final ExecutorService TRACKER_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "CW-Tracker"); thread.setDaemon(true); return thread;
    });
    private ContinueWatchingTracker() { }
    public static void setPlaybackSessionActive(boolean active) {
        Context next;
        boolean force;
        List<Runnable> deferred;
        synchronized (RUN_LOCK) {
            if (active) {
                playbackSessions++;
                return;
            }
            if (playbackSessions == 0) return;
            playbackSessions--;
            if (playbackSessions > 0) return;
            next = pendingContext;
            force = pendingForce;
            pendingContext = null;
            pendingForce = false;
            deferred = new ArrayList<>(deferredWork.values());
            deferredWork.clear();
        }
        if (next != null) runTracking(next, force, null);
        for (Runnable work : deferred) {
            try { work.run(); }
            catch (RuntimeException error) { Log.w(TAG, "Deferred playback work failed", error); }
        }
    }

    public static boolean deferDuringPlayback(String key, Runnable work) {
        synchronized (RUN_LOCK) {
            if (!isPlaybackSessionActive()) return false;
            deferredWork.put(key, work);
            return true;
        }
    }

    public static boolean isPlaybackSessionActive() { return playbackSessions > 0; }
    public static boolean isSyncExpired() { return lastGlobalSyncMs == 0 || System.currentTimeMillis() - lastGlobalSyncMs >= GLOBAL_SYNC_TTL_MS; }
    public static long getLastGlobalSyncMs() { return lastGlobalSyncMs; }
    public static String getLastSummary() { return lastSummary; }
    static void resetTrackingStateForTesting() {
        lastGlobalSyncMs = 0; isSyncRunning.set(false);
        synchronized (RUN_LOCK) {
            playbackSessions = 0;
            callbacks.clear();
            deferredWork.clear();
            forcePending = false;
            pendingContext = null;
            pendingForce = false;
        }
    }
    public static void runTracking(Context context, boolean force, Runnable onComplete) {
        if (context == null) { postCallback(onComplete); return; }
        Context app = context.getApplicationContext();
        long session = LocalAccountData.generation();
        if (!LocalAccountData.isCurrent(session)) { postCallback(onComplete); return; }
        synchronized (RUN_LOCK) {
            if (isPlaybackSessionActive()) {
                lastSummary = "Actualización pendiente al salir del reproductor";
                if (force || isSyncExpired()) {
                    pendingContext = app;
                    pendingForce |= force;
                }
                postCallback(onComplete);
                return;
            }
            if (isSyncRunning.get()) {
                if (onComplete != null) callbacks.add(onComplete);
                forcePending |= force;
                return;
            }
            if (!force && !isSyncExpired()) { postCallback(onComplete); return; }
            isSyncRunning.set(true);
            if (onComplete != null) callbacks.add(onComplete);
        }
        TRACKER_EXECUTOR.execute(() -> {
            boolean forced = force;
            boolean interrupted = false;
            List<AnimeItem> newEpisodes = new ArrayList<>();
            try {
                do {
                    List<FollowedAnime> followed = getFollowedAnimes(app, () -> !LocalAccountData.isCurrent(session));
                    if (followed == null) {
                        interrupted = true;
                        break;
                    }
                    int checked = checkFollowedAnimes(app, followed, forced, newEpisodes, session);
                    interrupted = isPlaybackSessionActive() || !LocalAccountData.isCurrent(session);
                    if (!interrupted && (checked > 0 || followed.isEmpty())) lastGlobalSyncMs = System.currentTimeMillis();
                    synchronized (RUN_LOCK) {
                        if (!forcePending || interrupted || isPlaybackSessionActive()) break;
                        forcePending = false; forced = true;
                    }
                } while (true);
                if (!interrupted && !isPlaybackSessionActive()) checkPendingEpisodes(app, newEpisodes, session);
            } catch (Exception error) {
                lastSummary = "No se pudo completar la actualización";
                Log.w(TAG, "Tracking failed", error);
            } finally {
                LocalAccountData.runIfCurrent(session, () -> notifyNewEpisodes(app, newEpisodes));
                List<Runnable> done;
                boolean retry;
                boolean retryForce;
                synchronized (RUN_LOCK) {
                    done = new ArrayList<>(callbacks); callbacks.clear(); isSyncRunning.set(false);
                    retryForce = forced || forcePending;
                    retry = interrupted || (isPlaybackSessionActive() && retryForce);
                    forcePending = false;
                }
                if (retry && LocalAccountData.isCurrent(session)) runTracking(app, retryForce, null);
                new Handler(Looper.getMainLooper()).post(() -> {
                    try {
                        com.example.anime.data.sync.SyncManager.getInstance(app).notifySyncComplete();
                    } catch (Exception error) {
                        Log.w(TAG, "Sync completion dispatch failed", error);
                    }
                    for (Runnable callback : done) {
                        try { callback.run(); }
                        catch (Exception error) { Log.w(TAG, "Tracking completion callback failed", error); }
                    }
                });
            }
        });
    }
    public static void runTracking(Context context, Runnable done) { runTracking(context, false, done); }
    public static void runTracking(Context context) { runTracking(context, false, null); }
    public static void runTrackingForce(Context context, Runnable done) { runTracking(context, true, done); }
    private static void postCallback(Runnable done) {
        if (done != null) new Handler(Looper.getMainLooper()).post(done);
    }

    public static class FollowedAnime {
        public final String animeId, titulo, detailUrl, fuente;
        public String posterUrl, broadcastDay;
        public int maxWatchedEpisode;
        public long lastUserWatchedAt, lastWeeklyEpisodeDetectedAt;
        public FollowedAnime(String id, String title, String poster, String url, String source, int max, long at) {
            animeId = id; titulo = title; posterUrl = poster; detailUrl = url; fuente = source;
            maxWatchedEpisode = max; lastUserWatchedAt = at;
        }
        public FollowedAnime(String id, String title, String poster, String url, String source, int max) {
            this(id, title, poster, url, source, max, 0L);
        }
    }
    /** Returns null when playback or a replaced worker interrupts the scan. */
    @Nullable
    public static List<FollowedAnime> getFollowedAnimes(Context ctx, BooleanSupplier cancelled) {
        long session = LocalAccountData.generation();
        BooleanSupplier stop = () -> isPlaybackSessionActive() || cancelled.getAsBoolean()
                || !LocalAccountData.isCurrent(session);
        if (stop.getAsBoolean()) return null;
        android.os.Trace.beginSection("Episode.tracking.followed");
        try {
            return collectFollowedAnimes(ctx, stop, session);
        } finally {
            android.os.Trace.endSection();
        }
    }

    @Nullable
    private static List<FollowedAnime> collectFollowedAnimes(Context ctx, BooleanSupplier stop, long session) {
        Map<String, FollowedAnime> result = new LinkedHashMap<>();
        if (ctx == null) return new ArrayList<>();
        LocalPersistenceManager local = LocalPersistenceManager.getInstance(ctx);
        WatchTrackingRepository tracking = WatchTrackingRepository.get(ctx);
        tracking.all(); // Refresh aliases from Room before resolving identity.
        if (stop.getAsBoolean()) return null;
        for (ContinueWatchingEntity cw : local.getContinueWatching()) {
            if (stop.getAsBoolean()) return null;
            addCandidate(ctx, result, cw.getTitulo(), cw.getImagenUrl(), cw.getDetailUrl(), cw.getFuente(), cw.getLastWatchedAt(), session);
        }
        if (stop.getAsBoolean()) return null;
        for (WatchHistoryEntity history : local.getWatchHistory()) {
            if (stop.getAsBoolean()) return null;
            if (!CompletedManager.hasValidatedCompletion(ctx, history)) addCandidate(ctx, result, history.getTitulo(), history.getImagenUrl(),
                    history.getDetailUrl(), history.getFuente(), history.getWatchedAt(), session);
        }
        if (stop.getAsBoolean()) return null;
        for (FavoriteAnimeEntity favorite : local.getFavorites()) {
            if (stop.getAsBoolean()) return null;
            addCandidate(ctx, result, favorite.getTitulo(), favorite.getImagenUrl(), favorite.getDetailUrl(), null, 0, session);
        }
        if (stop.getAsBoolean()) return null;
        for (WatchTrackingEntity row : tracking.all()) {
            if (stop.getAsBoolean()) return null;
            addCandidate(ctx, result, row.title, row.poster, row.detailUrl, row.source, tracking.state(row.animeId).lastPlayedAt, session);
        }
        if (stop.getAsBoolean()) return null;
        for (AnimeItem legacy : ContinueWatchingManager.getContinueWatchingItems(ctx)) {
            if (stop.getAsBoolean()) return null;
            addCandidate(ctx, result, legacy.getTitulo(), legacy.getImagenUrl(), legacy.getDetailUrl(), legacy.getFuente(), legacy.getLastWatchedAt(), session);
        }
        if (stop.getAsBoolean()) return null;
        List<FollowedAnime> list = new ArrayList<>(result.values());
        list.removeIf(anime -> anime.maxWatchedEpisode <= 0);
        list.sort((a, b) -> Long.compare(b.lastUserWatchedAt, a.lastUserWatchedAt));
        return list;
    }
    private static void addCandidate(Context ctx, Map<String, FollowedAnime> candidates, String title,
                                     String poster, String url, String source, long playedAt, long session) {
        if (url == null || url.isEmpty() || title == null || title.isEmpty()) return;
        String base = WatchedManager.getAnimeBaseUrl(url);
        if (CompletedManager.isCompleted(ctx, base) || DismissedContinueWatchingManager.isDismissed(ctx, title, base)) return;
        WatchTrackingRepository repo = WatchTrackingRepository.get(ctx);
        String actualSource = WatchTrackingRepository.source(base);
        LocalAccountData.runIfCurrent(session, () -> repo.link(title, poster, base, actualSource));
        String id = repo.identity(title, base);
        WatchTrackingState state = repo.state(id);
        int max = 0;
        Set<Integer> seen = repo.watched(title, base, state);
        for (int ep : seen) max = Math.max(max, ep);
        boolean allAvailableSeen = false;
        if (state.available != null && !state.available.isEmpty()) {
            boolean allInSeen = true;
            for (Object epObj : state.available) {
                int ep = epObj instanceof Number ? ((Number) epObj).intValue() : -1;
                if (ep <= 0 || !seen.contains(ep)) {
                    allInSeen = false;
                    break;
                }
            }
            allAvailableSeen = allInSeen;
        }
        if (state.finished && (allAvailableSeen
                || (playedAt > 0 && System.currentTimeMillis() - playedAt > MAX_HISTORY_SCAN_AGE_MS))) return;
        FollowedAnime previous = candidates.get(id);
        if (previous != null) {
            previous.maxWatchedEpisode = Math.max(previous.maxWatchedEpisode, max);
            previous.lastUserWatchedAt = Math.max(previous.lastUserWatchedAt, playedAt);
            return;
        }
        FollowedAnime anime = new FollowedAnime(id, title, poster, base, actualSource, max, Math.max(playedAt, state.lastPlayedAt));
        anime.broadcastDay = BroadcastScheduleResolver.resolveBroadcastDayFast(ctx, id, title, base);
        candidates.put(id, anime);
    }

    private static int checkFollowedAnimes(Context ctx, List<FollowedAnime> animes, boolean force,
                                           List<AnimeItem> newEpisodes, long session) {
        WatchTrackingRepository repo = WatchTrackingRepository.get(ctx);
        SharedPreferences prefs = ctx.getSharedPreferences("watch_tracking_scheduler", Context.MODE_PRIVATE);
        int start = animes.isEmpty() ? 0 : Math.floorMod(prefs.getInt("cursor", 0), animes.size());
        int scanned = 0, failed = 0, succeeded = 0, visited = 0;
        for (; visited < animes.size() && (force || scanned < MAX_FOLLOWED_ANIMES_TO_SCAN); visited++) {
            if (isPlaybackSessionActive() || !LocalAccountData.isCurrent(session)) break;
            FollowedAnime anime = animes.get((start + visited) % animes.size());
            WatchTrackingState state = repo.state(anime.animeId);
            long latest = 0;
            if (state.checkedAt != null) {
                for (Object atObj : state.checkedAt.values()) {
                    long at = atObj instanceof Number ? ((Number) atObj).longValue() : 0L;
                    latest = Math.max(latest, at);
                }
            }
            long ttl = BroadcastScheduleResolver.isInAiringWindow(anime.broadcastDay) ? PER_ANIME_TTL_MS : RECOVERY_TTL_MS;
            if (!force && System.currentTimeMillis() - latest < ttl) continue;
            scanned++;
            resolveAlternative(ctx, anime, force, session);
            state = repo.state(anime.animeId);
            boolean success = false;
            for (Map.Entry<String, String> entry : new ArrayList<>(state.sources.entrySet())) {
                if (isPlaybackSessionActive() || !LocalAccountData.isCurrent(session)) break;
                long observedAt = System.currentTimeMillis();
                AnimeDetail detail = fetchAnimeDetail(ctx, entry.getValue(), entry.getKey());
                if (detail == null || detail.getSeasons() == null || detail.getSeasons().isEmpty()) { failed++; continue; }
                LocalAccountData.runIfCurrent(session, () -> {
                    AnimeItem candidate = repo.reconcile(anime.titulo, anime.posterUrl, entry.getValue(), entry.getKey(), detail, observedAt, false);
                    if (candidate != null) saveCandidate(ctx, candidate, newEpisodes);
                });
                success = true;
            }
            if (!success) Log.d(TAG, "No successful observation for " + anime.animeId);
            else succeeded++;
        }
        int next = start + visited;
        if (!animes.isEmpty()) LocalAccountData.runIfCurrent(session,
                () -> prefs.edit().putInt("cursor", next % animes.size()).apply());
        lastSummary = isPlaybackSessionActive() ? "Actualización pendiente al salir del reproductor"
                : failed > 0 ? "Revisados " + scanned + " animes · " + failed + " fuentes sin respuesta"
                : "Actualizado · " + scanned + " animes revisados";
        return succeeded;
    }
    private static void resolveAlternative(Context ctx, FollowedAnime anime, boolean force, long session) {
        WatchTrackingRepository repo = WatchTrackingRepository.get(ctx);
        WatchTrackingState state = repo.state(anime.animeId);
        if (!"animeav1".equals(anime.fuente) && !"jkanime".equals(anime.fuente)) return;
        String target = "animeav1".equals(anime.fuente) ? "jkanime" : "animeav1";
        if (state.sources.containsKey(target)) return;
        SharedPreferences prefs = ctx.getSharedPreferences("watch_tracking_scheduler", Context.MODE_PRIVATE);
        String key = "resolve_" + anime.animeId + "_" + target;
        if (!force && System.currentTimeMillis() - prefs.getLong(key, 0) < RECOVERY_TTL_MS) return;
        LocalAccountData.runIfCurrent(session, () -> prefs.edit().putLong(key, System.currentTimeMillis()).apply());
        try {
            List<AnimeItem> matches = "animeav1".equals(target) ? new AnimeAV1Scraper().search(anime.titulo) : new JKAnimeScraper().search(anime.titulo);
            for (AnimeItem match : matches) if (CanonicalAnimeUtil.isSameTrackedAnime(
                    anime.titulo, anime.detailUrl, match.getTitulo(), match.getDetailUrl())) {
                LocalAccountData.runIfCurrent(session,
                        () -> repo.link(anime.titulo, anime.posterUrl, match.getDetailUrl(), target));
                break;
            }
        } catch (Exception error) { Log.w(TAG, "Source resolution failed for " + anime.animeId); }
    }
    @Nullable public static AnimeDetail fetchAnimeDetail(Context ctx, String url, String source) {
        try {
            JKAnimeScraper.invalidateDetailCache(url);
            AnimeDetail detail = "animeav1".equals(source) ? AnimeAV1Scraper.getAnimeDetail(url)
                    : "animev1".equals(source) ? AnimeV1Scraper.getAnimeDetail(url) : JKAnimeScraper.getAnimeDetail(url);
            if (detail != null) {
                AnimeDetailActivity.invalidateMemoryDetailCache(url);
                CacheRepository.getInstance(ctx).cacheAnimeDetail(url, detail.getTitle(), detail.getPoster(),
                        detail.getDescription(), GsonInstance.getInstance().toJson(detail), source);
            }
            return detail;
        } catch (Exception error) { Log.w(TAG, "Detail observation failed for source " + source); return null; }
    }
    private static void saveCandidate(Context ctx, AnimeItem candidate, List<AnimeItem> newEpisodes) {
        String id = WatchTrackingRepository.get(ctx).identity(candidate.getTitulo(), candidate.getDetailUrl());
        if (!com.example.anime.data.ContinueWatchingHistoryManager.saveContinueWatchingInRoom(ctx, id, candidate)) return;
        HomeFragment.saveToHistory(ctx, candidate);
        NextEpisodeValidator.removePendingForEpisodeUrl(ctx, candidate.getDetailUrl());
        if (candidate.isNewEpisode()) {
            newEpisodes.add(candidate);
        }
    }
    private static void notifyNewEpisodes(Context ctx, List<AnimeItem> episodes) {
        com.example.anime.ui.notifications.EpisodeNotificationStore.publishItems(ctx, episodes);
        com.example.anime.ui.notifications.EpisodePushRegistration.schedule(ctx);
    }
    public static void syncRecentEpisodes(Context ctx, List<AnimeItem> recentItems) {
        if (ctx == null || recentItems == null || recentItems.isEmpty() || isPlaybackSessionActive()) return;
        long session = LocalAccountData.generation();
        TRACKER_EXECUTOR.execute(() -> {
            List<AnimeItem> newEpisodes = new ArrayList<>();
            try {
                List<FollowedAnime> followed = getFollowedAnimes(ctx, () -> !LocalAccountData.isCurrent(session));
                if (followed == null) return;
                for (AnimeItem recent : recentItems) {
                    if (isPlaybackSessionActive()) break;
                    for (FollowedAnime anime : followed) {
                        if (!CanonicalAnimeUtil.isSameTrackedAnime(anime.titulo, anime.detailUrl, recent.getTitulo(), recent.getDetailUrl())) continue;
                        LocalAccountData.runIfCurrent(session,
                                () -> reconcileVerifiedEpisode(ctx, recent, false, newEpisodes));
                        break;
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "syncRecentEpisodes failed", t);
            } finally {
                LocalAccountData.runIfCurrent(session, () -> notifyNewEpisodes(ctx, newEpisodes));
                new Handler(Looper.getMainLooper()).post(() -> com.example.anime.data.sync.SyncManager.getInstance(ctx).notifySyncComplete());
            }
        });
    }
    public static void reconcileVerifiedEpisode(Context ctx, AnimeItem item, boolean wasPending) {
        List<AnimeItem> newEpisodes = new ArrayList<>();
        reconcileVerifiedEpisode(ctx, item, wasPending, newEpisodes);
        notifyNewEpisodes(ctx, newEpisodes);
    }
    private static void reconcileVerifiedEpisode(Context ctx, AnimeItem item, boolean wasPending,
                                                  List<AnimeItem> newEpisodes) {
        WatchTrackingRepository repo = WatchTrackingRepository.get(ctx);
        int ep = WatchedManager.extractEpisodeNumber(item.getDetailUrl());
        if (ep <= 0) return;
        Episode episode = new Episode();
        episode.setDetailUrl(item.getDetailUrl());
        episode.setEpisodeNumberInt(ep);
        String preview = item.getPreviewUrl();
        if (preview == null || preview.isEmpty()) preview = item.getImagenUrl();
        episode.setThumbnail(preview);
        Season season = new Season("Temporada");
        season.setEpisodes(java.util.Collections.singletonList(episode));
        AnimeDetail detail = new AnimeDetail();
        detail.setSeasons(java.util.Collections.singletonList(season));
        String poster = item.getPosterUrl();
        if (poster == null || poster.isEmpty()) poster = item.getImagenUrl();
        AnimeItem candidate = repo.reconcile(item.getTitulo(), poster, item.getDetailUrl(),
                WatchTrackingRepository.source(item.getDetailUrl()), detail, System.currentTimeMillis(), wasPending);
        if (candidate != null) {
            if (preview != null && !preview.isEmpty()) {
                candidate.setEpisodeThumbnailUrl(preview);
            }
            saveCandidate(ctx, candidate, newEpisodes);
        }
    }
    private static void checkPendingEpisodes(Context ctx, List<AnimeItem> newEpisodes, long session) {
        for (AnimeItem item : NextEpisodeValidator.findAvailablePendingEpisodes(ctx)) {
            try {
                if (isPlaybackSessionActive()) break;
                LocalAccountData.runIfCurrent(session,
                        () -> reconcileVerifiedEpisode(ctx, item, true, newEpisodes));
            } catch (Throwable t) {
                Log.w(TAG, "checkPendingEpisodes item execution failed", t);
            }
        }
    }
}
