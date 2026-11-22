package com.example.anime.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

/**
 * Entidad Room para "Continuar viendo" con progreso exacto.
 */
@Entity(tableName = "continue_watching")
public class ContinueWatchingEntity {

    @PrimaryKey
    @NonNull
    private String animeId;

    private String titulo;
    private String imagenUrl;
    private String previewUrl;
    private String posterUrl;
    private String detailUrl;
    private String fuente;

    private String episodeUrl;
    private int episodeNumber;
    private long progressMs;
    private long durationMs;
    private long lastWatchedAt;
    @androidx.room.ColumnInfo(defaultValue = "0")
    private long replayStartedAt;
    private boolean hasNewEpisode;
    private long newEpisodeDetectedAt;
    private long updatedAt;
    private int version;
    private int progressPercent;
    private String broadcastDay;
    private long lastWeeklyEpisodeDetectedAt;

    public ContinueWatchingEntity() {}

    @Ignore
    public ContinueWatchingEntity(String animeId, String titulo, String imagenUrl,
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

    public String getPreviewUrl() { return previewUrl; }
    public void setPreviewUrl(String previewUrl) { this.previewUrl = previewUrl; }

    public String getPosterUrl() { return posterUrl; }
    public void setPosterUrl(String posterUrl) { this.posterUrl = posterUrl; }

    public long getNewEpisodeDetectedAt() { return newEpisodeDetectedAt; }
    public void setNewEpisodeDetectedAt(long newEpisodeDetectedAt) { this.newEpisodeDetectedAt = newEpisodeDetectedAt; }

    public String getEffectiveImageUrl() {
        if (previewUrl != null && !previewUrl.trim().isEmpty() && !previewUrl.trim().equalsIgnoreCase("null") && !previewUrl.trim().equalsIgnoreCase("undefined")) {
            return previewUrl.trim();
        }
        if (posterUrl != null && !posterUrl.trim().isEmpty() && !posterUrl.trim().equalsIgnoreCase("null") && !posterUrl.trim().equalsIgnoreCase("undefined")) {
            return posterUrl.trim();
        }
        return imagenUrl != null ? imagenUrl.trim() : "";
    }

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

    public String getBroadcastDay() { return broadcastDay; }
    public void setBroadcastDay(String broadcastDay) { this.broadcastDay = broadcastDay; }

    public long getLastWeeklyEpisodeDetectedAt() { return lastWeeklyEpisodeDetectedAt; }
    public void setLastWeeklyEpisodeDetectedAt(long lastWeeklyEpisodeDetectedAt) { this.lastWeeklyEpisodeDetectedAt = lastWeeklyEpisodeDetectedAt; }

    public String getFormattedProgress() {
        if (durationMs <= 0) return "";
        long seconds = progressMs / 1000L;
        long totalSeconds = durationMs / 1000L;
        if (totalSeconds <= 0) return "";
        long minutes = seconds / 60L;
        long totalMinutes = totalSeconds / 60L;
        return minutes + ":" + String.format("%02d", seconds % 60) +
               " / " + totalMinutes + ":" + String.format("%02d", totalSeconds % 60);
    }
}
