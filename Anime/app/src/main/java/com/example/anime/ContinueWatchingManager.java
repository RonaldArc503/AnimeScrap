package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.app.Activity;

import androidx.annotation.Nullable;

import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.data.ContinueWatchingHistoryManager;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.tracking.WatchTrackingRepository;

import java.util.List;

public final class ContinueWatchingManager {

    /**
     * Nombre de la SharedPreferences para el historial de "Continuar viendo".
     * Expuesto como público para que SyncManager pueda restaurar los datos en ella.
     */
    public static final String PREFS_HISTORY = "watch_history";
    private static final String KEY_HISTORY = "history_urls";

    private static final String PREFS_NEW_EPISODES = "continue_watching_new_episodes";
    private static final String KEY_NEW_EPISODE_URLS = "new_episode_urls";

    /**
     * Nombre de la SharedPreferences para el progreso de reproducción.
     * Expuesto como público para que SyncManager pueda restaurar los datos en ella.
     */
    public static final String PREFS_PROGRESS = "video_progress";
    private static final String PREFIX_MS = "progress_ms_";
    private static final String PREFIX_SEC = "progress_sec_";
    private static final String PREFIX_DURATION = "duration_ms_";
    public static final long MIN_CONTINUE_PROGRESS_MS = 15_000L;

    private ContinueWatchingManager() {}

    /**
     * Obtiene el nombre de la SharedPreferences de historial (para uso externo, ej. SyncManager).
     */
    public static String getPrefsHistory() {
        return PREFS_HISTORY;
    }

    /**
     * Obtiene el nombre de la SharedPreferences de progreso (para uso externo, ej. SyncManager).
     */
    public static String getPrefsProgress() {
        return PREFS_PROGRESS;
    }

    /** Devuelve la lista de items en "Continuar viendo" en orden reciente. */
    public static List<AnimeItem> getContinueWatchingItems(Context context) {
        List<AnimeItem> items = new java.util.ArrayList<>();
        if (context == null) return items;

        java.util.Set<String> newEpisodeUrls = readNewEpisodeUrls(context);
        SharedPreferences prefs = context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");

        if (raw != null && !raw.isEmpty()) {
            String[] entries = raw.split("\\|\\|");
            for (String entry : entries) {
                if (entry == null || entry.trim().isEmpty()) continue;
                String[] parts = entry.split("\\|", 4);
                if (parts.length < 4) continue;

                String titulo = parts[0];
                String episodio = parts[1];
                String imagen = parts[2];
                String urlRaw = parts[3];

                String url;
                String fuente;
                if (urlRaw.contains("@@")) {
                    int sep = urlRaw.indexOf("@@");
                    url = WatchedManager.cleanUrl(urlRaw.substring(0, sep));
                    fuente = urlRaw.substring(sep + 2);
                } else {
                    url = WatchedManager.cleanUrl(urlRaw);
                    fuente = "";
                }

                if (url.isEmpty()) continue;
                boolean isEntryNew = newEpisodeUrls.contains(normalizeEpisodeUrlForFlag(url));
                if (WatchedManager.isWatched(context, url) && !isEntryNew) continue;

                AnimeItem item = new AnimeItem(titulo, episodio, imagen, url, 0);
                if (fuente.isEmpty()) {
                    if (url.contains("animeav1.com")) fuente = "animeav1";
                    else if (url.contains("animev1.com")) fuente = "animev1";
                }
                if (!fuente.isEmpty()) item.setFuente(fuente);
                item.setNewEpisode(isEntryNew);
                items.add(0, item);
            }
        }

        List<AnimeItem> deduplicated = new java.util.ArrayList<>();
        for (AnimeItem candidate : items) {
            boolean alreadyPresent = false;
            for (AnimeItem existing : deduplicated) {
                if (com.example.anime.utils.CanonicalAnimeUtil.isSameAnime(
                        existing.getTitulo(), existing.getDetailUrl(),
                        candidate.getTitulo(), candidate.getDetailUrl())) {
                    alreadyPresent = true;
                    break;
                }
            }
            if (!alreadyPresent) {
                deduplicated.add(candidate);
            }
        }

        return deduplicated;
    }

    /** Limpia historial de continuar viendo y sus flags de episodios nuevos. */
    public static void clearContinueWatching(Context context) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_HISTORY)
                .apply();

        context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_NEW_EPISODE_URLS)
                .apply();
    }

    public static final class ResumeTarget {
        private final AnimeItem episodeItem;
        private final long progressMs;
        private final boolean hasProgress;
        private final boolean fromHistory;

        ResumeTarget(AnimeItem episodeItem, long progressMs, boolean hasProgress, boolean fromHistory) {
            this.episodeItem = episodeItem;
            this.progressMs = progressMs;
            this.hasProgress = hasProgress;
            this.fromHistory = fromHistory;
        }

        public AnimeItem getEpisodeItem() {
            return episodeItem;
        }

        public long getProgressMs() {
            return progressMs;
        }

        public boolean hasProgress() {
            return hasProgress;
        }

        public boolean isFromHistory() {
            return fromHistory;
        }
    }

    public static long getSavedProgressMs(Context context, String detailUrl) {
        return savedProgressMs(context, detailUrl, true);
    }

    /** Read projection for Home; persistence is owned by playback, migration and sync. */
    public static long readSavedProgressMs(Context context, String detailUrl) {
        return savedProgressMs(context, detailUrl, false);
    }

    private static long savedProgressMs(Context context, String detailUrl, boolean persistFallback) {
        if (detailUrl == null || detailUrl.trim().isEmpty()) return 0L;

        SharedPreferences prefs = context.getSharedPreferences(PREFS_PROGRESS, Context.MODE_PRIVATE);
        String cleanUrl = WatchedManager.cleanUrl(detailUrl);
        String identity = normalizeEpisodeIdentity(cleanUrl);

        if (identity != null && !identity.isEmpty()) {
            long ms = prefs.getLong(PREFIX_MS + identity, 0L);
            if (ms > 0) return ms;
        }

        if (!cleanUrl.isEmpty()) {
            long ms = prefs.getLong(PREFIX_MS + cleanUrl, 0L);
            if (ms > 0) return ms;
        }

        long ms = prefs.getLong(PREFIX_MS + detailUrl, 0L);
        if (ms > 0) return ms;

        if (identity != null && !identity.isEmpty()) {
            float sec = prefs.getFloat(PREFIX_SEC + identity, 0f);
            if (sec > 0) return (long) (sec * 1000f);
        }

        if (!cleanUrl.isEmpty()) {
            float sec = prefs.getFloat(PREFIX_SEC + cleanUrl, 0f);
            if (sec > 0) return (long) (sec * 1000f);
        }

        float secDirect = prefs.getFloat(cleanUrl.isEmpty() ? detailUrl : cleanUrl, 0f);
        if (secDirect > 0) return (long) (secDirect * 1000f);

        secDirect = prefs.getFloat(detailUrl, 0f);
        if (secDirect > 0) return (long) (secDirect * 1000f);

        // Fallback a LocalPersistenceManager (Room/Memoria sincronizado con la nube)
        try {
            long roomMs = LocalPersistenceManager.getInstance(context).getEpisodeProgressMs(cleanUrl.isEmpty() ? detailUrl : cleanUrl);
            if (roomMs > 0L) {
                String saveKey = (identity != null && !identity.isEmpty()) ? PREFIX_MS + identity : PREFIX_MS + cleanUrl;
                if (persistFallback) prefs.edit().putLong(saveKey, roomMs).apply();
                return roomMs;
            }
        } catch (Exception ignored) {}

        return 0L;
    }

    public static boolean hasMeaningfulProgress(Context context, String detailUrl) {
        return getSavedProgressMs(context, detailUrl) >= MIN_CONTINUE_PROGRESS_MS;
    }

    /**
     * Guarda la duración real del episodio en SharedPreferences (misma clave que el progreso).
     */
    public static void saveDurationMs(Context context, String detailUrl, long durationMs) {
        if (context == null || detailUrl == null || detailUrl.trim().isEmpty() || durationMs <= 0) return;
        String clean = WatchedManager.cleanUrl(detailUrl);
        if (clean.isEmpty()) return;
        context.getSharedPreferences(PREFS_PROGRESS, Context.MODE_PRIVATE)
                .edit()
                .putLong(PREFIX_DURATION + clean, durationMs)
                .apply();
    }

    public static void saveProgressMs(Context context, String detailUrl, long progressMs) {
        if (context == null || detailUrl == null || detailUrl.trim().isEmpty() || progressMs <= 0) return;
        String clean = WatchedManager.cleanUrl(detailUrl);
        if (clean.isEmpty()) return;
        String identity = normalizeEpisodeIdentity(clean);
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS_PROGRESS, Context.MODE_PRIVATE).edit();
        if (identity != null && !identity.isEmpty()) {
            editor.putLong(PREFIX_MS + identity, progressMs);
        }
        editor.putLong(PREFIX_MS + clean, progressMs);
        editor.apply();
    }

    /**
     * Lee la duración real guardada del episodio. Retorna 0 si no hay duración guardada.
     */
    public static long getSavedDurationMs(Context context, String detailUrl) {
        return savedDurationMs(context, detailUrl, true);
    }

    public static long readSavedDurationMs(Context context, String detailUrl) {
        return savedDurationMs(context, detailUrl, false);
    }

    private static long savedDurationMs(Context context, String detailUrl, boolean persistFallback) {
        if (context == null || detailUrl == null || detailUrl.trim().isEmpty()) return 0L;
        String clean = WatchedManager.cleanUrl(detailUrl);
        if (clean.isEmpty()) return 0L;
        long spDuration = context.getSharedPreferences(PREFS_PROGRESS, Context.MODE_PRIVATE)
                .getLong(PREFIX_DURATION + clean, 0L);
        if (spDuration > 0L) return spDuration;
        try {
            long roomDuration = LocalPersistenceManager.getInstance(context).getEpisodeDurationMs(clean);
            if (roomDuration > 0L) {
                if (persistFallback) saveDurationMs(context, clean, roomDuration);
                return roomDuration;
            }
        } catch (Exception ignored) {}
        return 0L;
    }

    public static void clearSavedProgress(Context context, String detailUrl) {
        if (context == null || detailUrl == null || detailUrl.trim().isEmpty()) return;
        String cleanUrl = WatchedManager.cleanUrl(detailUrl);
        String identity = normalizeEpisodeIdentity(cleanUrl);
        if (identity == null && cleanUrl.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_PROGRESS, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        if (identity != null && !identity.isEmpty()) {
            editor.remove(PREFIX_MS + identity);
            editor.remove(PREFIX_SEC + identity);
        }
        if (!cleanUrl.isEmpty()) {
            editor.remove(PREFIX_MS + cleanUrl);
            editor.remove(PREFIX_SEC + cleanUrl);
            editor.remove(PREFIX_DURATION + cleanUrl);
            editor.remove(cleanUrl);
        }
        editor.remove(PREFIX_MS + detailUrl);
        editor.remove(detailUrl);
        editor.apply();
        android.util.Log.d("ContinueWatchingManager", "Progress cleared for: " + cleanUrl);
    }

    @Nullable
    public static ResumeTarget resolveResumeTarget(
            Context context,
            String animeDetailUrl,
            String animeTitle,
            String posterUrl,
            String fuente,
            @Nullable List<Season> seasons
    ) {
        ContinueWatchingEntity replay = findActiveReplay(context, animeTitle, animeDetailUrl);
        if (replay != null) {
            AnimeItem item = new AnimeItem(replay.getTitulo(), "Episodio " + replay.getEpisodeNumber(),
                    replay.getEffectiveImageUrl(), replay.getEpisodeUrl(), 0);
            item.setFuente(replay.getFuente());
            item.setPreviewUrl(replay.getPreviewUrl());
            item.setPosterUrl(replay.getPosterUrl());
            item.setReplayStartedAt(replay.getReplayStartedAt());
            item.setProgressMs(replay.getProgressMs());
            item.setDurationMs(replay.getDurationMs());
            return new ResumeTarget(item, item.getProgressMs(), item.getProgressMs() > 0L, true);
        }
        AnimeItem historyItem = findHistoryItemForAnime(context, animeDetailUrl);
        if (historyItem != null) {
            long progressMs = getSavedProgressMs(context, historyItem.getDetailUrl());
            return new ResumeTarget(historyItem, progressMs, progressMs > 5000L, true);
        }

        AnimeItem firstEpisode = buildFirstEpisodeItem(animeTitle, posterUrl, fuente, seasons);
        if (firstEpisode == null) return null;
        return new ResumeTarget(firstEpisode, 0L, false, false);
    }

    @Nullable
    public static ContinueWatchingEntity findActiveReplay(
            Context context, String title, String url) {
        if (url == null || url.isEmpty()) return null;
        String animeId = WatchTrackingRepository.get(context).identity(title, url);
        ContinueWatchingEntity entry =
                LocalPersistenceManager.getInstance(context).getContinueWatchingEntry(animeId);
        return entry != null && entry.getReplayStartedAt() > 0L ? entry : null;
    }

    public static void prepareEpisodeReplay(Context context, AnimeItem item) {
        if (context == null || item == null || item.getReplayStartedAt() > 0L
                || !WatchedManager.isWatched(context, item.getDetailUrl(), item.getTitulo())) return;
        item.setReplayStartedAt(System.currentTimeMillis());
        item.setProgressMs(0L);
        item.setNewEpisode(false);
        ContinueWatchingHistoryManager.removeEpisodeFromHistory(context, item);
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    public static void openEpisode(Context context, AnimeItem item) {
        if (context == null || item == null || item.getDetailUrl() == null) return;
        String cleanUrl = WatchedManager.cleanUrl(item.getDetailUrl());
        if (cleanUrl.isEmpty()) return;

        item.setDetailUrl(cleanUrl);
        item.setLastWatchedAt(System.currentTimeMillis());
        DismissedContinueWatchingManager.undismissAnime(context, item.getTitulo(), cleanUrl);

        item.setNewEpisode(com.example.anime.tracking.WatchTrackingRepository.get(context).isNew(item.getTitulo(), cleanUrl, getSavedProgressMs(context, cleanUrl)));

        if (item.getReplayStartedAt() <= 0L && !WatchedManager.isWatched(context, cleanUrl, item.getTitulo())) {
            HomeFragment.saveToHistory(context, item);

            // BRIDGE: Registrar automáticamente en WatchHistory (historial parcial)
            // para que cualquier anime que el usuario empezó a ver esté en su historial,
            // incluso si solo vio parte del episodio y no lo completó.
            try {
                long progressMs = getSavedProgressMs(context, cleanUrl);
                WatchedHistoryManager.addWatchedEpisode(context, item, progressMs);
                android.util.Log.d("ContinueWatchingManager", "Partial watch recorded in History: " + cleanUrl);
            } catch (Exception e) {
                android.util.Log.w("ContinueWatchingManager", "Failed to record partial history: " + e.getMessage());
            }
        }

        Intent intent = new Intent(context, EpisodeDetailActivity.class);
        intent.putExtra("anime_item", item);
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(intent);
    }

    public static String buildEpisodeShortLabel(AnimeItem item) {
        if (item == null) return "episodio";

        int episodeNumber = extractEpisodeNumber(item);
        if (episodeNumber > 0) return "E" + episodeNumber;

        String raw = item.getEpisodio();
        if (raw == null || raw.trim().isEmpty()) return "episodio";
        return raw.trim();
    }

    public static String formatTime(long ms) {
        long seconds = ms / 1000L;
        long minutes = seconds / 60L;
        long hours = minutes / 60L;
        seconds %= 60L;
        minutes %= 60L;
        return hours > 0
                ? String.format("%d:%02d:%02d", hours, minutes, seconds)
                : String.format("%02d:%02d", minutes, seconds);
    }

    @Nullable
    private static AnimeItem findHistoryItemForAnime(Context context, String animeDetailUrl) {
        String targetBaseUrl = getAnimeBaseUrl(animeDetailUrl);
        if (targetBaseUrl.isEmpty()) return null;
        java.util.Set<String> newEpisodeUrls = readNewEpisodeUrls(context);

        SharedPreferences prefs = context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");
        if (raw == null || raw.isEmpty()) return null;

        String[] entries = raw.split("\\|\\|");
        for (int i = entries.length - 1; i >= 0; i--) {
            String entry = entries[i];
            if (entry == null || entry.trim().isEmpty()) continue;

            String[] parts = entry.split("\\|", 4);
            if (parts.length < 4) continue;

            String title = parts[0];
            String episode = parts[1];
            String image = parts[2];
            String urlRaw = parts[3];

            String episodeUrl;
            String fuente = "";
            if (urlRaw.contains("@@")) {
                int separatorIndex = urlRaw.indexOf("@@");
                episodeUrl = WatchedManager.cleanUrl(urlRaw.substring(0, separatorIndex));
                fuente = urlRaw.substring(separatorIndex + 2);
            } else {
                episodeUrl = WatchedManager.cleanUrl(urlRaw);
            }

            if (!getAnimeBaseUrl(episodeUrl).equals(targetBaseUrl)
                    && !com.example.anime.utils.CanonicalAnimeUtil.isSameAnime(title, episodeUrl, null, animeDetailUrl)) continue;
            boolean isEntryNew = newEpisodeUrls.contains(normalizeEpisodeUrlForFlag(episodeUrl));
            if (WatchedManager.isWatched(context, episodeUrl, title) && !isEntryNew) continue;

            AnimeItem item = new AnimeItem(title, episode, image, episodeUrl, 0);
            if (fuente.isEmpty()) {
                if (episodeUrl.contains("animeav1.com")) fuente = "animeav1";
                else if (episodeUrl.contains("animev1.com")) fuente = "animev1";
            }
            if (!fuente.isEmpty()) item.setFuente(fuente);
            return item;
        }

        return null;
    }

    @Nullable
    private static AnimeItem buildFirstEpisodeItem(
            String animeTitle,
            String posterUrl,
            String fuente,
            @Nullable List<Season> seasons
    ) {
        if (seasons == null || seasons.isEmpty()) return null;

        Episode firstEpisode = null;
        int firstEpisodeNumber = Integer.MAX_VALUE;

        for (Season season : seasons) {
            if (season == null || season.getEpisodes() == null) continue;
            for (Episode episode : season.getEpisodes()) {
                if (episode == null || WatchedManager.cleanUrl(episode.getDetailUrl()).isEmpty()) continue;
                int candidateNumber = extractEpisodeNumber(episode);
                if (firstEpisode == null) {
                    firstEpisode = episode;
                    firstEpisodeNumber = candidateNumber > 0 ? candidateNumber : Integer.MAX_VALUE;
                    continue;
                }
                if (candidateNumber > 0 && candidateNumber < firstEpisodeNumber) {
                    firstEpisode = episode;
                    firstEpisodeNumber = candidateNumber;
                }
            }
        }

        if (firstEpisode == null) return null;

        AnimeItem item = new AnimeItem(
                animeTitle,
                buildEpisodeLabel(firstEpisode),
                posterUrl,
                firstEpisode.getDetailUrl(),
                0
        );
        item.setFuente(fuente);
        return item;
    }

    private static String buildEpisodeLabel(Episode episode) {
        if (episode == null) return "Episodio";
        if (episode.getTitle() != null && !episode.getTitle().trim().isEmpty()) {
            return episode.getTitle().trim();
        }
        if (episode.getEpisodeNumber() != null && !episode.getEpisodeNumber().trim().isEmpty()) {
            return "Episodio " + episode.getEpisodeNumber().trim();
        }
        int episodeNumber = extractEpisodeNumber(episode);
        return episodeNumber > 0 ? "Episodio " + episodeNumber : "Episodio";
    }

    private static int extractEpisodeNumber(AnimeItem item) {
        if (item == null) return -1;
        int fromUrl = WatchedManager.extractEpisodeNumber(item.getDetailUrl());
        if (fromUrl > 0) return fromUrl;
        String raw = item.getEpisodio();
        if (raw == null) return -1;
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(\\d+)").matcher(raw);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : -1;
    }

    private static int extractEpisodeNumber(Episode episode) {
        if (episode == null) return -1;
        if (episode.getEpisodeNumberInt() > 0) return episode.getEpisodeNumberInt();
        if (episode.getEpisodeNumber() != null) {
            try {
                return Integer.parseInt(episode.getEpisodeNumber().trim());
            } catch (Exception ignored) {}
        }
        return WatchedManager.extractEpisodeNumber(episode.getDetailUrl());
    }

    private static String normalizeEpisodeIdentity(String url) {
        if (url == null) return null;
        String clean = url.trim();
        int queryIndex = clean.indexOf('?');
        if (queryIndex >= 0) clean = clean.substring(0, queryIndex);
        int hashIndex = clean.indexOf('#');
        if (hashIndex >= 0) clean = clean.substring(0, hashIndex);
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        return clean;
    }

    private static String normalizeEpisodeUrlForFlag(String detailUrl) {
        return WatchedManager.cleanUrl(detailUrl);
    }

    private static java.util.Set<String> readNewEpisodeUrls(Context context) {
        java.util.Set<String> result = new java.util.HashSet<>();
        if (context == null) return result;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NEW_EPISODES, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_NEW_EPISODE_URLS, "");
        if (raw == null || raw.isEmpty()) return result;
        for (String url : raw.split("\\|\\|")) {
            String clean = normalizeEpisodeUrlForFlag(url);
            if (!clean.isEmpty()) result.add(clean);
        }
        return result;
    }

    private static String getAnimeBaseUrl(String url) {
        return WatchedManager.getAnimeBaseUrl(url);
    }
}
