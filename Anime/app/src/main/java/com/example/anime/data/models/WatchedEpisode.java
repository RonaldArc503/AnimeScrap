package com.example.anime.data.models;

/**
 * Modelo para episodio visto almacenado en Firestore (users/{uid}/watchedEpisodes/{episodeUrl}).
 * Representa un episodio específico que el usuario ha visto, con progreso exacto.
 */
public class WatchedEpisode {

    public static final String SUBCOLLECTION = "watchedEpisodes";

    private String episodeUrl;        // URL normalizada del episodio (PK)
    private String animeDetailUrl;    // URL base del anime
    private int episodeNumber;
    private String animeTitle;        // Título del anime para mostrar
    private String imageUrl;          // URL de la imagen
    private long watchedAt;           // Timestamp de cuando se vio
    private long progressMs;          // Milisegundos exactos de progreso
    private long durationMs;          // Duración total del episodio
    private boolean completed;        // Si el episodio se vio completo
    private String userId;            // UID del usuario

    public WatchedEpisode() {
        this.watchedAt = System.currentTimeMillis();
        this.completed = false;
    }

    public WatchedEpisode(String episodeUrl, String animeDetailUrl,
                           int episodeNumber, String userId) {
        this();
        this.episodeUrl = episodeUrl;
        this.animeDetailUrl = animeDetailUrl;
        this.episodeNumber = episodeNumber;
        this.userId = userId;
    }

    // --- Getters y Setters ---

    public String getEpisodeUrl() { return episodeUrl; }
    public void setEpisodeUrl(String episodeUrl) { this.episodeUrl = episodeUrl; }

    public String getAnimeDetailUrl() { return animeDetailUrl; }
    public void setAnimeDetailUrl(String animeDetailUrl) { this.animeDetailUrl = animeDetailUrl; }

    public int getEpisodeNumber() { return episodeNumber; }
    public void setEpisodeNumber(int episodeNumber) { this.episodeNumber = episodeNumber; }

    public String getAnimeTitle() { return animeTitle; }
    public void setAnimeTitle(String animeTitle) { this.animeTitle = animeTitle; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public long getWatchedAt() { return watchedAt; }
    public void setWatchedAt(long watchedAt) { this.watchedAt = watchedAt; }

    public long getProgressMs() { return progressMs; }
    public void setProgressMs(long progressMs) { this.progressMs = progressMs; }

    public long getDurationMs() { return durationMs; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }

    public boolean isCompleted() { return completed; }
    public void setCompleted(boolean completed) { this.completed = completed; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
}