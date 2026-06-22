package com.example.anime.data.models;

/**
 * Historial de episodios vistos con progreso exacto.
 * Almacenado en Firestore (users/{uid}/watchHistory/{animeId}).
 * Este modelo UNIFICA WatchHistoryManager, ProgressManager, PositionRestorer
 * y ContinueWatchingManager en un solo registro.
 */
public class WatchHistoryEntry {

    public static final String SUBCOLLECTION = "watchHistory";

    // Identificador del anime (animeId = detailUrl base normalizado)
    private String animeId;

    // Metadatos del anime
    private String titulo;
    private String imagenUrl;
    private String detailUrl;    // URL base del anime
    private String fuente;

    // Último episodio visto
    private String lastEpisodeUrl;
    private int lastEpisodeNumber;
    private int episodeNumber;

    // Progreso exacto
    private long progressMs;       // Milisegundos exactos donde quedó
    private long durationMs;       // Duración total del episodio
    private int progressPercent;   // 0-100

    // Timestamps
    private long watchedAt;        // Última vez que se vio
    private long completedAt;      // Cuándo se completó (0 si en progreso)
    private boolean completed;     // true si el anime está completado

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
    }

    // --- Getters y Setters ---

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

    /** Calcula si el episodio está casi terminado (>= 90%) */
    public boolean isNearCompletion() {
        return durationMs > 0 && progressPercent >= 90;
    }

    /** Actualiza el progreso en milisegundos y recalcula el porcentaje */
    public void updateProgress(long currentMs, long totalDurationMs) {
        this.progressMs = currentMs;
        this.durationMs = totalDurationMs;
        if (totalDurationMs > 0) {
            this.progressPercent = (int) ((currentMs * 100) / totalDurationMs);
            this.progressPercent = Math.min(progressPercent, 100);
        }
        this.watchedAt = System.currentTimeMillis();
    }

    /** Marca como completado */
    public void markCompleted() {
        this.completed = true;
        this.completedAt = System.currentTimeMillis();
        this.progressPercent = 100;
    }
}