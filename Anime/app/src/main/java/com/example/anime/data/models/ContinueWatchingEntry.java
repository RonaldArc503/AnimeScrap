package com.example.anime.data.models;

import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.google.firebase.firestore.IgnoreExtraProperties;

@IgnoreExtraProperties
public class ContinueWatchingEntry {

    public static final String SUBCOLLECTION = "continueWatching";

    private String trackingStateJson;
    public String getTrackingStateJson() { return trackingStateJson; }
    public void setTrackingStateJson(String value) { trackingStateJson = value; }
    private String playbackGeneration;
    public String getPlaybackGeneration() { return playbackGeneration; }
    public void setPlaybackGeneration(String value) { playbackGeneration = value; }

    private String animeId;
    private String titulo;
    private String imagenUrl;
    private String detailUrl;
    private String fuente;

    private String episodeUrl;
    private int episodeNumber;
    private long progressMs;
    private long durationMs;
    private long lastWatchedAt;
    private long replayStartedAt;
    private boolean hasNewEpisode;
    private long updatedAt;
    private int version;
    private int progressPercent;

    public ContinueWatchingEntry() {}

    public ContinueWatchingEntry(String animeId, String titulo, String imagenUrl,
                                  String detailUrl, String fuente) {
        this.animeId = animeId;
        this.titulo = titulo;
        this.imagenUrl = imagenUrl;
        this.detailUrl = detailUrl;
        this.fuente = fuente;
        this.lastWatchedAt = System.currentTimeMillis();
        this.hasNewEpisode = false;
        this.updatedAt = System.currentTimeMillis();
        this.version = 1;
        this.progressPercent = 0;
    }

    public String getAnimeId() { return animeId; }
    public void setAnimeId(String animeId) { this.animeId = animeId; }

    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }

    public String getImagenUrl() { return imagenUrl; }
    public void setImagenUrl(String imagenUrl) { this.imagenUrl = imagenUrl; }

    public String getDetailUrl() { return detailUrl; }
    public void setDetailUrl(String detailUrl) { this.detailUrl = detailUrl; }

    public String getFuente() { return fuente; }
    public void setFuente(String fuente) { this.fuente = fuente; }

    public String getEpisodeUrl() { return episodeUrl; }
    public void setEpisodeUrl(String episodeUrl) { this.episodeUrl = episodeUrl; }

    public int getEpisodeNumber() { return episodeNumber; }
    public void setEpisodeNumber(int episodeNumber) { this.episodeNumber = episodeNumber; }

    public long getProgressMs() { return progressMs; }
    public void setProgressMs(long progressMs) { this.progressMs = progressMs; }

    public long getDurationMs() { return durationMs; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }

    public long getLastWatchedAt() { return lastWatchedAt; }
    public void setLastWatchedAt(long lastWatchedAt) { this.lastWatchedAt = lastWatchedAt; }

    public long getReplayStartedAt() { return replayStartedAt; }
    public void setReplayStartedAt(long replayStartedAt) { this.replayStartedAt = replayStartedAt; }

    public boolean isHasNewEpisode() { return hasNewEpisode; }
    public void setHasNewEpisode(boolean hasNewEpisode) { this.hasNewEpisode = hasNewEpisode; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }

    public int getProgressPercent() { return progressPercent; }
    public void setProgressPercent(int progressPercent) { this.progressPercent = progressPercent; }

    public ContinueWatchingEntity toEntity() {
        ContinueWatchingEntity entity = new ContinueWatchingEntity(
                animeId, titulo, imagenUrl, detailUrl, fuente);
        entity.setEpisodeUrl(episodeUrl);
        entity.setEpisodeNumber(episodeNumber);
        entity.setProgressMs(progressMs);
        entity.setDurationMs(durationMs);
        entity.setLastWatchedAt(lastWatchedAt);
        entity.setReplayStartedAt(replayStartedAt);
        entity.setHasNewEpisode(hasNewEpisode);
        entity.setUpdatedAt(updatedAt);
        entity.setVersion(version);
        entity.setProgressPercent(progressPercent);
        return entity;
    }

    public String getFormattedProgress() {
        if (durationMs <= 0) return "";
        long seconds = progressMs / 1000L;
        long totalSeconds = durationMs / 1000L;
        long minutes = seconds / 60L;
        long totalMinutes = totalSeconds / 60L;
        return minutes + ":" + String.format("%02d", seconds % 60) +
               " / " + totalMinutes + ":" + String.format("%02d", totalSeconds % 60);
    }
}
