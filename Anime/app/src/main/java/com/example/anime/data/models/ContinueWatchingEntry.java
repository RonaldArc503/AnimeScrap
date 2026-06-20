package com.example.anime.data.models;

/**
 * "Continuar viendo" almacenado en Firestore (users/{uid}/continueWatching/{animeId}).
 * Representa el punto exacto donde el usuario dejó un anime para retomarlo después.
 */
public class ContinueWatchingEntry {

    public static final String SUBCOLLECTION = "continueWatching";

    private String animeId;
    private String titulo;
    private String imagenUrl;
    private String detailUrl;       // URL base del anime
    private String fuente;

    private String episodeUrl;      // URL exacta del episodio donde quedó
    private int episodeNumber;
    private long progressMs;        // Milisegundos exactos
    private long durationMs;        // Duración total del episodio
    private long lastWatchedAt;     // Último timestamp
    private boolean hasNewEpisode;  // Si hay episodio nuevo disponible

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

    public boolean isHasNewEpisode() { return hasNewEpisode; }
    public void setHasNewEpisode(boolean hasNewEpisode) { this.hasNewEpisode = hasNewEpisode; }

    /** Formatea el progreso para mostrar en UI */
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