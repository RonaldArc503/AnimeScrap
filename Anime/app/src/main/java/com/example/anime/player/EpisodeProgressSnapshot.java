package com.example.anime.player;

import com.example.anime.models.AnimeItem;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.ContinueWatchingEntity;

/** Identidad y metadatos inmutables de una escritura; nunca referencia la Activity. */
public final class EpisodeProgressSnapshot {
    public final String url, title, image, source, episodeText;
    public final String thumbnailUrl, posterUrl;
    public final int episodeNumber, dayOfWeek;
    public final long durationMs, itemProgressMs, newEpisodeDetectedAt;
    public final boolean newEpisode;
    public final long replayStartedAt;

    public EpisodeProgressSnapshot(AnimeItem item, int episodeNumber, long durationMs) {
        this.url = item.getDetailUrl();
        this.title = item.getTitulo();
        this.image = item.getEffectiveImageUrl();
        this.thumbnailUrl = item.getPreviewUrl();
        this.posterUrl = item.getPosterUrl();
        this.source = item.getFuente();
        this.episodeText = item.getEpisodio();
        this.dayOfWeek = item.getDayOfWeek();
        this.itemProgressMs = item.getProgressMs();
        this.newEpisode = item.isNewEpisode();
        this.newEpisodeDetectedAt = item.getNewEpisodeDetectedAt();
        this.episodeNumber = episodeNumber;
        this.durationMs = durationMs;
        this.replayStartedAt = item.getReplayStartedAt();
    }

    public AnimeItem toAnimeItem() {
        AnimeItem item = new AnimeItem(title, episodeText, image, url, dayOfWeek);
        item.setFuente(source);
        item.setPreviewUrl(thumbnailUrl);
        item.setPosterUrl(posterUrl);
        item.setProgressMs(itemProgressMs);
        item.setReplayStartedAt(replayStartedAt);
        item.setNewEpisode(newEpisode);
        item.setNewEpisodeDetectedAt(newEpisodeDetectedAt);
        return item;
    }

    /** Mismo contrato Room, construido solo con los datos de esta captura. */
    Records records(String animeId, long progressMs, long durationMs, long now) {
        String cleanUrl = com.example.anime.WatchedManager.cleanUrl(url);
        WatchHistoryEntity history = new WatchHistoryEntity(animeId, title, image,
                EpisodeUrlHelper.getAnimeBaseUrl(cleanUrl), source);
        history.setProgressMs(progressMs);
        history.setEpisodeNumber(episodeNumber);
        history.setLastEpisodeUrl(cleanUrl);
        history.setLastEpisodeNumber(episodeNumber);
        history.setWatchedAt(now);
        ContinueWatchingEntity continuing = new ContinueWatchingEntity(animeId, title, image, cleanUrl, source);
        continuing.setEpisodeUrl(cleanUrl);
        continuing.setEpisodeNumber(episodeNumber);
        continuing.setProgressMs(progressMs);
        continuing.setLastWatchedAt(now);
        continuing.setReplayStartedAt(replayStartedAt);
        continuing.setNewEpisodeDetectedAt(newEpisodeDetectedAt);
        continuing.setPreviewUrl(thumbnailUrl);
        continuing.setPosterUrl(posterUrl);
        if (durationMs > 0L) {
            history.setDurationMs(durationMs);
            continuing.setDurationMs(durationMs);
            continuing.setProgressPercent((int) Math.min(100L, (progressMs * 100L) / durationMs));
        }
        if (newEpisode) continuing.setHasNewEpisode(true);
        return new Records(history, continuing);
    }

    static final class Records {
        final WatchHistoryEntity history;
        final ContinueWatchingEntity continuing;
        Records(WatchHistoryEntity history, ContinueWatchingEntity continuing) {
            this.history = history;
            this.continuing = continuing;
        }
    }
}
