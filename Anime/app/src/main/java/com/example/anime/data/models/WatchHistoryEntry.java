package com.example.anime.data.models;

import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.google.firebase.firestore.IgnoreExtraProperties;

@IgnoreExtraProperties
public class WatchHistoryEntry {

    public static final String SUBCOLLECTION = "watchHistory";

    private String trackingStateJson;
    public String getTrackingStateJson() { return trackingStateJson; }
    public void setTrackingStateJson(String value) { trackingStateJson = value; }
    private String episodeHistoryJson;
    public String getEpisodeHistoryJson() { return episodeHistoryJson; }
    public void setEpisodeHistoryJson(String value) { episodeHistoryJson = value; }
    private String playbackGeneration;
    public String getPlaybackGeneration() { return playbackGeneration; }
    public void setPlaybackGeneration(String value) { playbackGeneration = value; }

    private String animeId;

    private String titulo;
    private String imagenUrl;
    private String detailUrl;
    private String fuente;

    private String lastEpisodeUrl;
    private int lastEpisodeNumber;
    private int episodeNumber;

    private long progressMs;
    private long durationMs;
    private int progressPercent;

    private long watchedAt;
    private long completedAt;
    private boolean completed;
    private long completionUpdatedAt;
    private String completionEvidenceJson;
    private long updatedAt;
    private int version;

    public WatchHistoryEntry() {}

    public WatchHistoryEntry(String animeId, String titulo, String imagenUrl,
                             String detailUrl, String fuente) {
        this.animeId = animeId;
        this.titulo = titulo;
        this.imagenUrl = imagenUrl;
        this.detailUrl = detailUrl;
        this.fuente = fuente;
        this.watchedAt = System.currentTimeMillis();
        this.completed = false;
        this.updatedAt = System.currentTimeMillis();
        this.version = 1;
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

    public String getLastEpisodeUrl() { return lastEpisodeUrl; }
    public void setLastEpisodeUrl(String lastEpisodeUrl) { this.lastEpisodeUrl = lastEpisodeUrl; }

    public int getLastEpisodeNumber() { return lastEpisodeNumber; }
    public void setLastEpisodeNumber(int lastEpisodeNumber) { this.lastEpisodeNumber = lastEpisodeNumber; }

    public int getEpisodeNumber() { return episodeNumber; }
    public void setEpisodeNumber(int episodeNumber) { this.episodeNumber = episodeNumber; }

    public long getProgressMs() { return progressMs; }
    public void setProgressMs(long progressMs) { this.progressMs = progressMs; }

    public long getDurationMs() { return durationMs; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }

    public int getProgressPercent() { return progressPercent; }
    public void setProgressPercent(int progressPercent) { this.progressPercent = progressPercent; }

    public long getWatchedAt() { return watchedAt; }
    public void setWatchedAt(long watchedAt) { this.watchedAt = watchedAt; }

    public long getCompletedAt() { return completedAt; }
    public void setCompletedAt(long completedAt) { this.completedAt = completedAt; }

    public boolean isCompleted() { return completed; }
    public void setCompleted(boolean completed) { this.completed = completed; }
    public long getCompletionUpdatedAt() { return completionUpdatedAt; }
    public void setCompletionUpdatedAt(long value) { completionUpdatedAt = value; }
    public String getCompletionEvidenceJson() { return completionEvidenceJson; }
    public void setCompletionEvidenceJson(String value) { completionEvidenceJson = value; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }

    public boolean isNearCompletion() {
        return durationMs > 0 && progressPercent >= 90;
    }

    public void updateProgress(long currentMs, long totalDurationMs) {
        this.progressMs = currentMs;
        this.durationMs = totalDurationMs;
        if (totalDurationMs > 0) {
            this.progressPercent = (int) ((currentMs * 100) / totalDurationMs);
            this.progressPercent = Math.min(progressPercent, 100);
        }
        this.watchedAt = System.currentTimeMillis();
    }

    public void markCompleted() {
        this.completed = true;
        this.completedAt = System.currentTimeMillis();
        this.progressPercent = 100;
        this.updatedAt = System.currentTimeMillis();
    }

    public WatchHistoryEntity toEntity() {
        WatchHistoryEntity entity = new WatchHistoryEntity(
                animeId, titulo, imagenUrl, detailUrl, fuente);
        entity.setLastEpisodeUrl(lastEpisodeUrl);
        entity.setLastEpisodeNumber(lastEpisodeNumber);
        entity.setEpisodeNumber(episodeNumber);
        entity.setProgressMs(progressMs);
        entity.setDurationMs(durationMs);
        entity.setProgressPercent(progressPercent);
        entity.setCompleted(completed);
        entity.setCompletionUpdatedAt(completionUpdatedAt);
        entity.setCompletionEvidenceJson(completionEvidenceJson);
        entity.setWatchedAt(watchedAt);
        entity.setCompletedAt(completedAt);
        entity.setUpdatedAt(updatedAt);
        entity.setVersion(version);
        return entity;
    }
}
