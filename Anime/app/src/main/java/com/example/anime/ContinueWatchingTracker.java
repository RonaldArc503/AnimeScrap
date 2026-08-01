package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.utils.NextEpisodeValidator;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Background service, independent of navigation, responsible for managing episode tracking.
 * Runs on app startup, manual sync, automatic sync, catalog update, and recent episodes update.
 *
 * For each anime followed by the user:
 * 1. Retrieve the last fully watched episode
 * 2. Check the currently available episodes
 * 3. Find the first unwatched episode
 * 4. If it exists: add/update it in Continue Watching, mark as New if just released
 * 5. If no unwatched episodes: temporarily remove from CW, continue monitoring
 */
public final class ContinueWatchingTracker {

    private static final String TAG = "ContinueWatchingTracker";
    private static final String PREFS_HISTORY = "watch_history";
    private static final String KEY_HISTORY = "history_urls";
    private static final int SCAN_BATCH_SIZE = 10;

    /** Minimum interval between full tracker runs (milliseconds). */
    private static final long TRACKER_COOLDOWN_MS = 30_000L;
    private static volatile long lastTrackerRunMs = 0L;
    private static volatile boolean playbackSessionActive = false;

    private static final ExecutorService TRACKER_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CW-Tracker");
        t.setDaemon(true);
        return t;
    });

    private ContinueWatchingTracker() {}

    /**
     * Toggles tracker pause while playback UI is active.
     */
    public static void setPlaybackSessionActive(boolean active) {
        playbackSessionActive = active;
        Log.d(TAG, active
                ? "Playback session active: pausing background tracker"
                : "Playback session ended: background tracker resumed");
    }

    public static boolean isPlaybackSessionActive() {
        return playbackSessionActive;
    }

    /**
     * Run the full tracking scan. Safe to call from any thread.
     * Posts results to the main thread via the provided callback.
     * Cooldown: ignores calls within 30s of the last full run.
     */
    public static void runTracking(Context context, Runnable onComplete) {
        if (context == null) return;
        if (playbackSessionActive) {
            Log.d(TAG, "Tracking skipped: playback session is active");
            if (onComplete != null) {
                new Handler(Looper.getMainLooper()).post(onComplete);
            }
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastTrackerRunMs < TRACKER_COOLDOWN_MS) return;
        lastTrackerRunMs = now;
        TRACKER_EXECUTOR.execute(() -> {
            try {
                if (playbackSessionActive) return;
                scanWatchedForNextEpisodes(context);
                if (playbackSessionActive) return;
                checkPendingEpisodes(context);
            } catch (Exception e) {
                Log.w(TAG, "Tracking error: " + e.getMessage());
            }
            if (onComplete != null) {
                new Handler(Looper.getMainLooper()).post(onComplete);
            }
        });
    }

    /** Simplified overload that runs tracking without callback. */
    public static void runTracking(Context context) {
        runTracking(context, null);
    }

    // ─────────────────────────────────────────────────────────────
    //  Watched-episode scan
    // ─────────────────────────────────────────────────────────────

    private static void scanWatchedForNextEpisodes(Context ctx) {
        if (playbackSessionActive) return;
        Set<String> watchedUrls = WatchedManager.getWatchedUrls(ctx);
        if (watchedUrls.isEmpty()) {
            Log.d(TAG, "No watched episodes found");
            return;
        }

        // Build max watched episode per anime
        Map<String, String> maxWatchedUrlByAnime = new HashMap<>();
        Map<String, Integer> maxEpNumByAnime = new HashMap<>();
        for (String wu : watchedUrls) {
            String clean = WatchedManager.cleanUrl(wu);
            if (clean.isEmpty()) continue;
            String base = WatchedManager.getAnimeBaseUrl(clean);
            if (base.isEmpty()) continue;
            int epNum = WatchedManager.extractEpisodeNumber(clean);
            if (epNum <= 0) continue;
            Integer currentMax = maxEpNumByAnime.get(base);
            if (currentMax == null || epNum > currentMax) {
                maxEpNumByAnime.put(base, epNum);
                maxWatchedUrlByAnime.put(base, clean);
            }
        }

        if (maxWatchedUrlByAnime.isEmpty()) return;

        // Get current CW URLs to avoid duplicates
        Set<String> cwUrls = getCurrentCwUrls(ctx);

        int processed = 0;
        for (Map.Entry<String, String> entry : maxWatchedUrlByAnime.entrySet()) {
            if (playbackSessionActive) return;
            if (processed >= SCAN_BATCH_SIZE) break;

            String baseUrl = entry.getKey();
            String maxUrl = entry.getValue();
            int maxEp = maxEpNumByAnime.get(baseUrl);

            // Build next episode URL
            String nextUrl = WatchedManager.buildNextEpisodeUrl(maxUrl);
            if (nextUrl == null || nextUrl.isEmpty()) continue;
            String cleanNextUrl = WatchedManager.cleanUrl(nextUrl);
            if (cleanNextUrl.isEmpty()) continue;
            int nextEpNum = WatchedManager.extractEpisodeNumber(cleanNextUrl);
            if (nextEpNum <= 0) continue;

            // Skip if already watched, in CW, or has earlier pending
            if (WatchedManager.isWatched(ctx, cleanNextUrl)) continue;
            if (cwUrls.contains(cleanNextUrl)) continue;
            if (hasEarlierPendingCwUrl(ctx, cwUrls, baseUrl, nextEpNum)) continue;

            // Check if the episode actually exists on the server
            boolean exists = NextEpisodeValidator.checkEpisodeExists(cleanNextUrl);
            if (playbackSessionActive) return;
            if (!exists) {
                // Save as pending for future monitoring
                String titulo = baseUrl.replaceFirst("https?://", "").replaceFirst("\\..*", "");
                AnimeItem placeholder = new AnimeItem(titulo, "Episodio " + maxEp, "", maxUrl, 0);
                NextEpisodeValidator.createPendingFromWatched(ctx, placeholder, cleanNextUrl, nextEpNum);
                continue;
            }

            // Episode exists — add to Continue Watching via callback to main thread
            String episodeLabel = "Episodio " + nextEpNum;

            // Look up better metadata from existing CW history for this anime
            String metaTitulo = lookupMetadataFromCw(ctx, baseUrl, 0);       // title
            String metaImagen = lookupMetadataFromCw(ctx, baseUrl, 1);       // image
            String metaFuente = lookupMetadataFromCw(ctx, baseUrl, 2);       // fuente
            if (metaTitulo == null) {
                metaTitulo = baseUrl.replaceFirst("https?://", "").replaceFirst("\\..*", "");
                // Try to resolve real title and poster from anime detail page
                try {
                    String detailUrl = baseUrl;
                    if (detailUrl.contains("animeav1.com")) {
                        AnimeDetail detail = AnimeAV1Scraper.getAnimeDetail(detailUrl);
                        if (detail != null) {
                            if (detail.getTitle() != null && !detail.getTitle().isEmpty()) {
                                metaTitulo = detail.getTitle();
                            }
                            if (detail.getPoster() != null && !detail.getPoster().isEmpty()) {
                                metaImagen = detail.getPoster();
                            }
                        }
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Failed to fetch anime detail metadata: " + e.getMessage());
                }
            }
            if (metaImagen == null) metaImagen = "";
            if (metaFuente == null || metaFuente.isEmpty()) {
                if (cleanNextUrl.contains("animeav1.com")) {
                    metaFuente = "animeav1";
                } else if (cleanNextUrl.contains("animev1.com")) {
                    metaFuente = "animev1";
                }
            }

            AnimeItem item = new AnimeItem(metaTitulo, episodeLabel, metaImagen, cleanNextUrl, 0);
            if (!metaFuente.isEmpty()) item.setFuente(metaFuente);
            item.setNewEpisode(true);

            final AnimeItem finalItem = item;
            final String logLabel = metaTitulo;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (playbackSessionActive) return;
                HomeFragment.markNewEpisodeFlag(ctx, cleanNextUrl);
                HomeFragment.saveToHistory(ctx, finalItem);
                Log.d(TAG, "Auto-added: " + logLabel + " - " + episodeLabel);
            });

            cwUrls.add(cleanNextUrl);
            processed++;
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  Pending-episode check (delegates to NextEpisodeValidator)
    // ─────────────────────────────────────────────────────────────

    private static void checkPendingEpisodes(Context ctx) {
        if (playbackSessionActive) return;
        NextEpisodeValidator.checkPendingNextEpisodes(ctx, TRACKER_EXECUTOR, newItem -> {
            if (playbackSessionActive) return;
            // This callback runs on the main thread
            String cleanUrl = WatchedManager.cleanUrl(newItem.getDetailUrl());
            if (cleanUrl.isEmpty()) return;
            if (WatchedManager.isWatched(ctx, cleanUrl)) {
                NextEpisodeValidator.removePendingForEpisodeUrl(ctx, cleanUrl);
                return;
            }
            // Ensure fuente is set from URL if still empty
            if (newItem.getFuente() == null || newItem.getFuente().isEmpty()) {
                if (cleanUrl.contains("animeav1.com")) newItem.setFuente("animeav1");
                else if (cleanUrl.contains("animev1.com")) newItem.setFuente("animev1");
            }
            HomeFragment.markNewEpisodeFlag(ctx, cleanUrl);
            newItem.setNewEpisode(true);
            HomeFragment.saveToHistory(ctx, newItem);
            NextEpisodeValidator.removePendingForEpisodeUrl(ctx, cleanUrl);
            Log.d(TAG, "Pending now available: " + newItem.getTitulo() + " - " + newItem.getEpisodio());
        });
    }

    // ─────────────────────────────────────────────────────────────
    //  Helpers
    // ─────────────────────────────────────────────────────────────

    private static Set<String> getCurrentCwUrls(Context ctx) {
        Set<String> urls = new HashSet<>();
        // Leer de Room primero (fuente de verdad sincronizada)
        try {
            List<ContinueWatchingEntity> roomEntries = LocalPersistenceManager.getInstance(ctx).getContinueWatching();
            if (roomEntries != null) {
                for (ContinueWatchingEntity entity : roomEntries) {
                    String clean = WatchedManager.cleanUrl(entity.getEpisodeUrl());
                    if (!clean.isEmpty()) urls.add(clean);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "getCurrentCwUrls from Room failed: " + e.getMessage());
        }
        // Complementar con SharedPreferences para datos legacy no migrados
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");
        if (!raw.isEmpty()) {
            for (String entry : raw.split("\\|\\|")) {
                String[] parts = entry.split("\\|", 4);
                if (parts.length < 4) continue;
                String urlRaw = parts[3];
                String url = urlRaw.contains("@@") ? urlRaw.substring(0, urlRaw.indexOf("@@")) : urlRaw;
                String clean = WatchedManager.cleanUrl(url);
                if (!clean.isEmpty()) urls.add(clean);
            }
        }
        return urls;
    }

    private static boolean hasEarlierPendingCwUrl(Context ctx, Set<String> cwUrls, String animeBase, int episodeNumber) {
        if (cwUrls == null || animeBase == null || episodeNumber <= 0) return false;
        for (String url : cwUrls) {
            String clean = WatchedManager.cleanUrl(url);
            if (clean.isEmpty()) continue;
            if (!animeBase.equals(WatchedManager.getAnimeBaseUrl(clean))) continue;
            int existingEp = WatchedManager.extractEpisodeNumber(clean);
            if (existingEp <= 0 || existingEp >= episodeNumber) continue;
            if (WatchedManager.isWatched(ctx, clean)) continue;
            return true;
        }
        return false;
    }

    /**
     * Look up existing CW history metadata for a given anime base URL.
     * @param type 0=title, 1=image, 2=fuente. Returns null if not found.
     */
    private static String lookupMetadataFromCw(Context ctx, String animeBaseUrl, int type) {
        // Leer de Room primero
        try {
            String roomAnimeId = LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);
            ContinueWatchingEntity roomEntry = LocalPersistenceManager.getInstance(ctx).getContinueWatchingEntry(roomAnimeId);
            if (roomEntry != null) {
                if (type == 0) {
                    String t = roomEntry.getTitulo();
                    if (t != null && !t.trim().isEmpty()) return t;
                }
                if (type == 1) {
                    String img = roomEntry.getImagenUrl();
                    if (img != null && !img.trim().isEmpty()) return img;
                }
                if (type == 2) {
                    String f = roomEntry.getFuente();
                    if (f != null && !f.trim().isEmpty()) return f;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "lookupMetadataFromCw Room failed: " + e.getMessage());
        }
        // Fallback a SharedPreferences
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");
        if (raw.isEmpty()) return null;
        for (String entry : raw.split("\\|\\|")) {
            String[] parts = entry.split("\\|", 4);
            if (parts.length < 4) continue;
            String urlRaw = parts[3];
            String url = urlRaw.contains("@@") ? urlRaw.substring(0, urlRaw.indexOf("@@")) : urlRaw;
            String clean = WatchedManager.cleanUrl(url);
            if (clean.isEmpty()) continue;
            if (!animeBaseUrl.equals(WatchedManager.getAnimeBaseUrl(clean))) continue;
            if (type == 0) return parts[0];
            if (type == 1) return parts[2];
            if (type == 2) {
                String fuente = urlRaw.contains("@@") ? urlRaw.substring(urlRaw.indexOf("@@") + 2) : "";
                return fuente.isEmpty() ? null : fuente;
            }
        }
        return null;
    }
}
