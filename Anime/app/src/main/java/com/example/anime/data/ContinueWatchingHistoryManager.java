package com.example.anime.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.Nullable;

import com.example.anime.ContinueWatchingManager;
import com.example.anime.DismissedContinueWatchingManager;
import com.example.anime.WatchedManager;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.database.entities.CachedAnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.NextEpisodeValidator;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Gestor modular para persistencia y sincronizaciÃ³n de historial de reproducciÃ³n
 * (Continuar Viendo) entre SharedPreferences, Room y flags de nuevos episodios.
 * ExtraÃ­do de HomeFragment para modularizar el God Object.
 */
public final class ContinueWatchingHistoryManager {

    private static final String TAG = "ContinueWatchingHistory";

    public static final String PREFS_HISTORY = "watch_history";
    public static final String KEY_HISTORY = "history_urls";
    public static final String PREFS_NEW_EPISODES = "continue_watching_new_episodes";
    public static final String KEY_NEW_EPISODE_URLS = "new_episode_urls";
    public static final int MAX_HISTORY = 30;
    public static final long CONTINUE_NOOP_PROGRESS_DELTA_MS = 2_000L;
    public static final long NEW_EPISODE_BADGE_TTL_MS = 24 * 60 * 60 * 1000L; // 24 horas

    private ContinueWatchingHistoryManager() {
        // Utility class
    }

    public static String normalizeEpisodeUrlForFlag(String detailUrl) {
        return WatchedManager.cleanUrl(detailUrl);
    }

    public static Set<String> readNewEpisodeUrls(Context context) {
        Set<String> result = new HashSet<>();
        if (context == null) return result;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_NEW_EPISODE_URLS, "");
        if (raw == null || raw.isEmpty()) return result;
        long now = System.currentTimeMillis();
        boolean needsCleanup = false;
        Set<String> activeUrls = new HashSet<>();

        for (String url : raw.split("\\|\\|")) {
            String clean = normalizeEpisodeUrlForFlag(url);
            if (clean.isEmpty()) continue;
            long flaggedAt = prefs.getLong("ts_" + clean, 0L);
            if (flaggedAt > 0L && (now - flaggedAt) > NEW_EPISODE_BADGE_TTL_MS) {
                needsCleanup = true;
                continue;
            }
            activeUrls.add(clean);
            result.add(clean);
        }
        if (needsCleanup) {
            writeNewEpisodeUrls(context, activeUrls);
        }
        return result;
    }

    public static void writeNewEpisodeUrls(Context context, Set<String> urls) {
        if (context == null) return;
        String joined = urls == null || urls.isEmpty() ? "" : String.join("||", urls);
        context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_NEW_EPISODE_URLS, joined)
                .apply();
    }

    public static void markNewEpisodeFlag(Context context, String detailUrl) {
        if (context == null) return;
        String clean = normalizeEpisodeUrlForFlag(detailUrl);
        if (clean.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE);
        Set<String> urls = readNewEpisodeUrls(context);
        if (urls.add(clean)) {
            writeNewEpisodeUrls(context, urls);
        }
        if (!prefs.contains("ts_" + clean)) {
            prefs.edit().putLong("ts_" + clean, System.currentTimeMillis()).apply();
        }
    }

    public static void clearNewEpisodeFlag(Context context, String detailUrl) {
        if (context == null) return;
        String clean = normalizeEpisodeUrlForFlag(detailUrl);
        if (clean.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE);
        Set<String> urls = readNewEpisodeUrls(context);
        if (urls.remove(clean)) {
            writeNewEpisodeUrls(context, urls);
        }
        prefs.edit().remove("ts_" + clean).apply();
    }

    public static void clearAllNewEpisodeFlags(Context context) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_NEW_EPISODE_URLS)
                .apply();
    }

    public static void dismissFromHistory(Context context, AnimeItem item) {
        if (item == null || context == null) return;
        DismissedContinueWatchingManager.dismissAnime(context, item.getTitulo(), item.getDetailUrl());
        NextEpisodeValidator.removePendingForAnime(context, item.getDetailUrl());
        NextEpisodeValidator.removePendingForEpisodeUrl(context, item.getDetailUrl());
        removeFromHistory(context, item);
    }

    public static void removeFromHistory(Context context, AnimeItem item) {
        removeFromHistory(context, item, false);
    }

    /** Automatic playback cleanup must not remove another episode of the same series. */
    public static void removeEpisodeFromHistory(Context context, AnimeItem item) {
        removeFromHistory(context, item, true);
    }

    private static void removeFromHistory(Context context, AnimeItem item, boolean episodeOnly) {
        if (item == null || item.getDetailUrl() == null || context == null) return;
        String cleanUrl = WatchedManager.cleanUrl(item.getDetailUrl());
        clearNewEpisodeFlag(context, cleanUrl);

        SharedPreferences prefs = context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");
        List<String> entries = retainedHistoryEntries(raw, item, episodeOnly);
        prefs.edit().putString(KEY_HISTORY, String.join("||", entries)).apply();

        bridgeRemoveContinueWatchingFromRoom(context, cleanUrl, item.getTitulo(), episodeOnly);
    }

    static List<String> retainedHistoryEntries(String raw, AnimeItem item, boolean episodeOnly) {
        String cleanUrl = WatchedManager.cleanUrl(item.getDetailUrl());
        List<String> entries = new ArrayList<>();
        if (!raw.isEmpty()) {
            for (String e : raw.split("\\|\\|")) {
                if (e.trim().isEmpty()) continue;
                String[] parts = e.split("\\|", 4);
                if (parts.length >= 4) {
                    String urlRaw = parts[3];
                    String existingUrl = urlRaw.contains("@@")
                            ? urlRaw.substring(0, urlRaw.indexOf("@@")) : urlRaw;
                    existingUrl = WatchedManager.cleanUrl(existingUrl);
                    String existingTitle = parts[0];
                    boolean sameEpisode = WatchedManager.normalize(existingUrl).equals(WatchedManager.normalize(cleanUrl));
                    if (!sameEpisode && (episodeOnly
                            || !CanonicalAnimeUtil.isSameTrackedAnime(existingTitle, existingUrl, item.getTitulo(), cleanUrl)))
                        entries.add(e);
                }
            }
        }
        return entries;
    }

    public static void saveToHistory(Context context, AnimeItem item) {
        if (item == null || item.getDetailUrl() == null || context == null) return;
        if (DismissedContinueWatchingManager.isDismissed(context, item.getTitulo(), item.getDetailUrl())) {
            Log.d(TAG, "saveToHistory: skipping permanently dismissed anime " + item.getTitulo());
            return;
        }

        // Limpiar URL antes de guardar
        String cleanDetailUrl = WatchedManager.cleanUrl(item.getDetailUrl());
        if (cleanDetailUrl.isEmpty()) return;
        if (WatchedManager.extractEpisodeNumber(cleanDetailUrl) <= 0) return;

        SharedPreferences prefs = context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");
        String animeBaseUrl = WatchedManager.getAnimeBaseUrl(cleanDetailUrl);
        String fuente = item.getFuente() != null ? item.getFuente() : "";
        long progressMs = ContinueWatchingManager.getSavedProgressMs(context, cleanDetailUrl);
        boolean hasNewEpisodeFlag = com.example.anime.tracking.WatchTrackingRepository.get(context).isNew(item.getTitulo(), cleanDetailUrl, progressMs);
        item.setNewEpisode(hasNewEpisodeFlag);

        if (shouldSkipNoOpContinueUpdate(context, item, cleanDetailUrl, animeBaseUrl, progressMs, hasNewEpisodeFlag, raw)) {
            return;
        }

        if (WatchedManager.isWatched(context, cleanDetailUrl) && !hasNewEpisodeFlag) {
            removeEpisodeFromHistory(context, item);
            return;
        }
        int epNum = WatchedManager.extractEpisodeNumber(cleanDetailUrl);
        int maxWatched = WatchedManager.getMaxWatchedEpisodeForAnime(context, animeBaseUrl);
        boolean isSequentialContinue = (epNum > 0 && maxWatched > 0 && epNum == maxWatched + 1);

        boolean isEligible = hasNewEpisodeFlag
                || progressMs >= ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS
                || isSequentialContinue;

        if (!isEligible) {
            return;
        }

        // Prefer existing CW metadata over URL-derived fallbacks from background scans
        String bestTitle = null;
        String bestImagen = null;
        String bestFuente = null;
        if (!raw.isEmpty()) {
            for (String e : raw.split("\\|\\|")) {
                if (e.trim().isEmpty()) continue;
                String[] p = e.split("\\|", 4);
                if (p.length < 4) continue;
                String euRaw = p[3];
                String eu = euRaw.contains("@@") ? euRaw.substring(0, euRaw.indexOf("@@")) : euRaw;
                String euClean = WatchedManager.cleanUrl(eu);
                if (euClean.isEmpty()) continue;
                if (!animeBaseUrl.equals(WatchedManager.getAnimeBaseUrl(euClean))
                        && !CanonicalAnimeUtil.isSameTrackedAnime(p[0], euClean, item.getTitulo(), cleanDetailUrl)) continue;
                if (bestTitle == null) {
                    String t = p[0];
                    if (t != null && !t.isEmpty() && !t.contains(".") && !t.startsWith("http")) {
                        bestTitle = t;
                    }
                }
                if (bestImagen == null) {
                    String img = p[2];
                    if (img != null && !img.isEmpty()) bestImagen = img;
                }
                if (bestFuente == null) {
                    String f = euRaw.contains("@@") ? euRaw.substring(euRaw.indexOf("@@") + 2) : "";
                    if (!f.isEmpty()) bestFuente = f;
                }
            }
        }
        String finalTitle = item.getTitulo();
        if (bestTitle != null && (finalTitle == null || finalTitle.contains(".") || finalTitle.startsWith("http") || finalTitle.length() < bestTitle.length())) {
            finalTitle = bestTitle;
        }
        String finalImagen = item.getImagenUrl();
        if (finalImagen != null) {
            String trimmed = finalImagen.trim();
            if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("null") || trimmed.equalsIgnoreCase("undefined")) {
                finalImagen = null;
            }
        }
        if (bestImagen != null && (finalImagen == null || finalImagen.isEmpty())) {
            String trimmedBest = bestImagen.trim();
            if (!trimmedBest.equalsIgnoreCase("null") && !trimmedBest.equalsIgnoreCase("undefined")) {
                finalImagen = trimmedBest;
            }
        }

        if (finalImagen == null || finalImagen.isEmpty() || finalImagen.startsWith("/")) {
            try {
                CachedAnimeDetail cached = CacheRepository.getInstance(context).peekAnimeDetail(animeBaseUrl);
                if (cached != null && cached.posterUrl != null && !cached.posterUrl.trim().isEmpty()) {
                    String p = cached.posterUrl.trim();
                    if (!p.equalsIgnoreCase("null") && !p.equalsIgnoreCase("undefined")) {
                        finalImagen = p;
                    }
                }
            } catch (Exception ignored) {}
        }

        if (finalImagen == null || finalImagen.isEmpty() || finalImagen.startsWith("/")) {
            try {
                LocalPersistenceManager lpm = LocalPersistenceManager.getInstance(context);
                List<ContinueWatchingEntity> cwList = lpm.getContinueWatching();
                if (cwList != null) {
                    for (ContinueWatchingEntity cw : cwList) {
                        if (cw != null && CanonicalAnimeUtil.isSameTrackedAnime(cw.getTitulo(), cw.getEpisodeUrl(), finalTitle, cleanDetailUrl)) {
                            if (cw.getImagenUrl() != null && !cw.getImagenUrl().trim().isEmpty() && !cw.getImagenUrl().equalsIgnoreCase("null")) {
                                finalImagen = cw.getImagenUrl().trim();
                                break;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        if (finalImagen != null && !finalImagen.isEmpty()) {
            finalImagen = finalImagen.trim();
            if (finalImagen.startsWith("//")) {
                finalImagen = "https:" + finalImagen;
            } else if (finalImagen.startsWith("/")) {
                if ("animeav1".equalsIgnoreCase(fuente) || cleanDetailUrl.contains("animeav1.com")) {
                    finalImagen = "https://animeav1.com" + finalImagen;
                } else {
                    finalImagen = "https://jkanime.net" + finalImagen;
                }
            }
            item.setImagenUrl(finalImagen);
        }

        if (bestFuente != null && (fuente == null || fuente.isEmpty())) {
            fuente = bestFuente;
        }

        boolean hasValidTitle = finalTitle != null && !finalTitle.trim().isEmpty()
                && !finalTitle.trim().equalsIgnoreCase("animeav1")
                && !finalTitle.trim().equalsIgnoreCase("animev1")
                && !finalTitle.trim().equalsIgnoreCase("jkanime")
                && !finalTitle.trim().equalsIgnoreCase("latinoyt")
                && !finalTitle.trim().startsWith("http");
        boolean hasValidImage = finalImagen != null && !finalImagen.trim().isEmpty()
                && !finalImagen.trim().equalsIgnoreCase("null")
                && !finalImagen.trim().equalsIgnoreCase("undefined");
        if (!hasValidTitle || !hasValidImage) return;

        String urlWithFuente = fuente.isEmpty() ? cleanDetailUrl : (cleanDetailUrl + "@@" + fuente);
        String newEntry = (finalTitle != null ? finalTitle : "") + "|"
                + (item.getEpisodio() != null ? item.getEpisodio() : "") + "|"
                + (finalImagen != null ? finalImagen : "") + "|"
                + urlWithFuente;

        List<String> entries = new ArrayList<>();
        if (!raw.isEmpty()) {
            for (String e : raw.split("\\|\\|")) {
                if (e.trim().isEmpty()) continue;
                String[] parts = e.split("\\|", 4);
                if (parts.length >= 4) {
                    String existingUrlRaw = parts[3];
                    String existingUrl = existingUrlRaw.contains("@@")
                            ? existingUrlRaw.substring(0, existingUrlRaw.indexOf("@@"))
                            : existingUrlRaw;
                    existingUrl = WatchedManager.cleanUrl(existingUrl);
                    String existingBaseUrl = WatchedManager.getAnimeBaseUrl(existingUrl);
                    String existingTitle = parts[0];
                    if (!existingUrl.equals(cleanDetailUrl)
                            && !animeBaseUrl.equals(existingBaseUrl)
                            && !CanonicalAnimeUtil.isSameTrackedAnime(existingTitle, existingUrl, finalTitle, cleanDetailUrl)) {
                        entries.add(e);
                    }
                }
            }
        }
        entries.add(newEntry);
        while (entries.size() > MAX_HISTORY) entries.remove(0);
        prefs.edit().putString(KEY_HISTORY, String.join("||", entries)).apply();

        bridgeContinueWatchingToRoom(context, item, cleanDetailUrl, animeBaseUrl);
    }

    public static void bridgeContinueWatchingToRoom(Context context, AnimeItem item, String cleanUrl, String animeBaseUrl) {
        writeContinueWatchingToRoom(context, item, cleanUrl, animeBaseUrl, null);
    }

    /** Used by the push reconciler on a Room worker before Home reads the projection. */
    public static boolean saveContinueWatchingInRoom(Context context, String animeId, AnimeItem item) {
        String url = WatchedManager.cleanUrl(item.getDetailUrl());
        return writeContinueWatchingToRoom(context, item, url, WatchedManager.getAnimeBaseUrl(url), animeId);
    }

    private static boolean writeContinueWatchingToRoom(Context context, AnimeItem item, String cleanUrl,
                                                       String animeBaseUrl, @Nullable String trackedId) {
        if (!isValidContinueItem(item)) {
            Log.d(TAG, "Bridge skipped: invalid item (no title/image) for: " + cleanUrl);
            return false;
        }
        try {
            LocalPersistenceManager lpm = LocalPersistenceManager.getInstance(context);
            String canonicalAnimeId = trackedId != null ? trackedId
                    : com.example.anime.tracking.WatchTrackingRepository.get(context).identity(item.getTitulo(), cleanUrl);
            String animeId = !canonicalAnimeId.isEmpty() ? canonicalAnimeId
                    : LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);

            ContinueWatchingEntity entity = new ContinueWatchingEntity(
                    animeId,
                    item.getTitulo(),
                    item.getImagenUrl(),
                    cleanUrl,
                    item.getFuente()
            );
            entity.setEpisodeUrl(cleanUrl);
            int epNumber = WatchedManager.extractEpisodeNumber(cleanUrl);
            if (epNumber > 0) entity.setEpisodeNumber(epNumber);
            if (item.isNewEpisode()) {
                entity.setHasNewEpisode(true);
            }
            long progressMs = item.getProgressMs() > 0 ? item.getProgressMs() : ContinueWatchingManager.getSavedProgressMs(context, cleanUrl);
            entity.setProgressMs(progressMs);
            long durationMs = item.getDurationMs() > 0 ? item.getDurationMs() : ContinueWatchingManager.getSavedDurationMs(context, cleanUrl);
            entity.setDurationMs(durationMs);
            if (durationMs > 0 && progressMs > 0) {
                entity.setProgressPercent((int) Math.min(100L, (progressMs * 100L) / durationMs));
            }
            long lastWatched = item.getLastWatchedAt();
            entity.setLastWatchedAt(lastWatched);
            entity.setHasNewEpisode(com.example.anime.tracking.WatchTrackingRepository.get(context).isNew(item.getTitulo(), cleanUrl, progressMs));
            Runnable write = () -> {
                ContinueWatchingEntity existing = lpm.getContinueWatchingEntry(animeId);
                if (existing != null && existing.getReplayStartedAt() > 0L) return;
                String preview = item.getPreviewUrl();
                String poster = item.getPosterUrl();
                if ((preview == null || preview.trim().isEmpty() || preview.trim().equalsIgnoreCase("null")) && existing != null) {
                    preview = existing.getPreviewUrl();
                }
                if ((poster == null || poster.trim().isEmpty() || poster.trim().equalsIgnoreCase("null")) && existing != null) {
                    poster = existing.getPosterUrl();
                }
                entity.setPreviewUrl(preview);
                entity.setPosterUrl(poster);

                long detectedAt = com.example.anime.tracking.WatchTrackingRepository.get(context)
                        .detectedAtForIdentity(animeId, epNumber);
                if (detectedAt <= 0) detectedAt = item.getNewEpisodeDetectedAt();
                if (detectedAt <= 0 && existing != null && existing.getEpisodeNumber() == epNumber) {
                    detectedAt = existing.getNewEpisodeDetectedAt();
                }
                entity.setNewEpisodeDetectedAt(detectedAt);

                String effImg = entity.getEffectiveImageUrl();
                if (!effImg.isEmpty()) {
                    entity.setImagenUrl(effImg);
                }

                lpm.saveContinueWatching(entity);
            };
            if (trackedId != null) write.run(); else lpm.executeAsync(write);
            Log.d(TAG, "Bridge ContinueWatching to Room: " + cleanUrl);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Bridge ContinueWatching to Room failed: " + e.getMessage());
            return false;
        }
    }

    public static void bridgeRemoveContinueWatchingFromRoom(Context context, String cleanUrl, @Nullable String animeTitle) {
        bridgeRemoveContinueWatchingFromRoom(context, cleanUrl, animeTitle, false);
    }

    private static void bridgeRemoveContinueWatchingFromRoom(Context context, String cleanUrl,
                                                              @Nullable String animeTitle, boolean episodeOnly) {
        try {
            String animeBaseUrl = WatchedManager.getAnimeBaseUrl(cleanUrl);
            String canonicalId = CanonicalAnimeUtil.getCanonicalAnimeId(animeTitle, cleanUrl);
            String legacyId = animeBaseUrl.isEmpty() ? "" : LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);
            LocalPersistenceManager lpm = LocalPersistenceManager.getInstance(context);
            lpm.executeAsync(() -> {
                if (episodeOnly) {
                    String trackedId = com.example.anime.tracking.WatchTrackingRepository.get(context)
                            .identity(animeTitle, cleanUrl);
                    if (!trackedId.isEmpty() && !trackedId.equals(canonicalId) && !trackedId.equals(legacyId)) {
                        lpm.removeContinueWatchingForEpisode(trackedId, cleanUrl);
                    }
                    if (!canonicalId.isEmpty()) lpm.removeContinueWatchingForEpisode(canonicalId, cleanUrl);
                    if (!legacyId.isEmpty() && !legacyId.equals(canonicalId)) {
                        lpm.removeContinueWatchingForEpisode(legacyId, cleanUrl);
                    }
                    return;
                }
                if (!canonicalId.isEmpty()) lpm.removeContinueWatching(canonicalId);
                if (!legacyId.isEmpty() && !legacyId.equals(canonicalId)) lpm.removeContinueWatching(legacyId);
            });
            Log.d(TAG, "Bridge remove ContinueWatching from Room: " + cleanUrl);
        } catch (Exception e) {
            Log.w(TAG, "Bridge remove ContinueWatching from Room failed: " + e.getMessage());
        }
    }

    public static boolean shouldSkipNoOpContinueUpdate(Context context,
                                                        AnimeItem item,
                                                        String cleanDetailUrl,
                                                        String animeBaseUrl,
                                                        long progressMs,
                                                        boolean hasNewEpisodeFlag,
                                                        String rawHistory) {
        if (context == null || item == null) return false;
        boolean sameEpisodeInHistory = false;
        if (rawHistory != null && !rawHistory.isEmpty()) {
            for (String entry : rawHistory.split("\\|\\|")) {
                if (entry == null || entry.trim().isEmpty()) continue;
                String[] parts = entry.split("\\|", 4);
                if (parts.length < 4) continue;
                String urlRaw = parts[3];
                String existingUrl = urlRaw.contains("@@")
                        ? urlRaw.substring(0, urlRaw.indexOf("@@"))
                        : urlRaw;
                existingUrl = WatchedManager.cleanUrl(existingUrl);
                if (cleanDetailUrl.equals(existingUrl)) {
                    sameEpisodeInHistory = true;
                    break;
                }
            }
        }

        ContinueWatchingEntity existing = null;
        try {
            String animeId = com.example.anime.tracking.WatchTrackingRepository.get(context).identity(item.getTitulo(), cleanDetailUrl);
            existing = LocalPersistenceManager.getInstance(context).getContinueWatchingEntry(animeId);
        } catch (Exception ignored) {}

        if (!sameEpisodeInHistory && existing == null) return false;

        String existingEpisodeUrl = "";
        if (existing != null) {
            existingEpisodeUrl = WatchedManager.cleanUrl(existing.getEpisodeUrl());
            if (existingEpisodeUrl.isEmpty()) {
                existingEpisodeUrl = WatchedManager.cleanUrl(existing.getDetailUrl());
            }
        }

        if (!existingEpisodeUrl.isEmpty() && !cleanDetailUrl.equals(existingEpisodeUrl)) {
            return false;
        }

        long existingProgressMs = existing != null ? Math.max(0L, existing.getProgressMs()) : progressMs;
        boolean progressChanged = Math.abs(progressMs - existingProgressMs) >= CONTINUE_NOOP_PROGRESS_DELTA_MS;

        boolean storedNewFlag = readNewEpisodeUrls(context).contains(normalizeEpisodeUrlForFlag(cleanDetailUrl));
        boolean existingHasNew = storedNewFlag || (existing != null && existing.isHasNewEpisode());
        boolean newFlagChanged = hasNewEpisodeFlag != existingHasNew;

        boolean metadataMissing = false;
        if (existing != null) {
            metadataMissing = isBlank(existing.getTitulo()) || isBlank(existing.getImagenUrl());
        }

        boolean metadataChanged = existing == null || !java.util.Objects.equals(item.getFuente(), existing.getFuente())
                || !java.util.Objects.equals(item.getTitulo(), existing.getTitulo())
                || !java.util.Objects.equals(item.getImagenUrl(), existing.getImagenUrl());
        return !progressChanged && !newFlagChanged && !metadataMissing && !metadataChanged;
    }

    public static boolean isValidContinueItem(AnimeItem item) {
        if (item == null) return false;
        String t = item.getTitulo();
        String i = item.getImagenUrl();
        if (t == null || t.trim().isEmpty() || t.trim().equalsIgnoreCase("null")
                || t.trim().equalsIgnoreCase("animeav1") || t.trim().equalsIgnoreCase("jkanime")
                || t.trim().startsWith("http")) return false;
        return i != null && !i.trim().isEmpty() && !i.trim().equalsIgnoreCase("null");
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
