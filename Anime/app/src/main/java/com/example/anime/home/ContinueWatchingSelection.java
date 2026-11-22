package com.example.anime.home;

import com.example.anime.ContinueWatchingManager;
import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;
import java.util.Map;

/** Preserves resume/next-episode precedence when Room and legacy history overlap. */
public final class ContinueWatchingSelection {
    private ContinueWatchingSelection() { }

    public static void add(Map<String, AnimeItem> selected, String identity, AnimeItem item) {
        AnimeItem existing = selected.get(identity);
        if (existing == null) {
            selected.put(identity, item);
            return;
        }
        int episode = WatchedManager.extractEpisodeNumber(item.getDetailUrl());
        int previousEpisode = WatchedManager.extractEpisodeNumber(existing.getDetailUrl());
        boolean partial = item.getProgressMs() >= ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS;
        boolean previousPartial = existing.getProgressMs() >= ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS;
        boolean replace;
        if ((item.getReplayStartedAt() > 0L) != (existing.getReplayStartedAt() > 0L)) {
            replace = item.getReplayStartedAt() > 0L;
        } else if (item.getReplayStartedAt() > 0L) {
            replace = item.getLastWatchedAt() > existing.getLastWatchedAt();
        } else if (partial != previousPartial) {
            replace = partial;
        } else if (episode != previousEpisode) {
            replace = item.getLastWatchedAt() != existing.getLastWatchedAt()
                    ? item.getLastWatchedAt() > existing.getLastWatchedAt() : episode > previousEpisode;
        } else {
            replace = item.getProgressMs() > existing.getProgressMs()
                    || item.getLastWatchedAt() > existing.getLastWatchedAt();
        }
        if (!replace) return;
        if (empty(item.getPreviewUrl())) item.setPreviewUrl(existing.getPreviewUrl());
        if (empty(item.getPosterUrl())) item.setPosterUrl(existing.getPosterUrl());
        if (item.getLastWatchedAt() <= 0) item.setLastWatchedAt(existing.getLastWatchedAt());
        if (episode == previousEpisode) {
            if (item.getNewEpisodeDetectedAt() <= 0) item.setNewEpisodeDetectedAt(existing.getNewEpisodeDetectedAt());
            if (item.getProgressMs() <= 0) item.setProgressMs(existing.getProgressMs());
            if (item.getDurationMs() <= 0) item.setDurationMs(existing.getDurationMs());
        }
        item.setImagenUrl(item.getEffectiveImageUrl());
        selected.put(identity, item);
    }

    /** A release moves the series once; later playback can overtake it regardless of its badge. */
    public static int compareActivity(AnimeItem a, AnimeItem b) {
        int order = Long.compare(Math.max(b.getLastWatchedAt(), b.getNewEpisodeDetectedAt()),
                Math.max(a.getLastWatchedAt(), a.getNewEpisodeDetectedAt()));
        return order != 0 ? order : Long.compare(b.getLastWatchedAt(), a.getLastWatchedAt());
    }

    private static boolean empty(String value) { return value == null || value.isEmpty(); }
}
