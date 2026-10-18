package com.example.anime.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Entidad Room para episodios marcados como vistos.
 * Cada registro = un episodio visto (URL normalizada como PK).
 * 
 * Versión mejorada con campos para sincronización en Firestore.
 */
@Entity(tableName = "watched_episodes",
        indices = {
            @Index(value = {"animeDetailUrl"}),
            @Index(value = {"userId"}),
            @Index(value = {"isSynced"}),
            @Index(value = {"animeDetailUrl", "episodeNumber"})
        })
public class WatchedEpisodeEntity {

    @PrimaryKey
    @NonNull
    private String episodeUrl;       // URL normalizada del episodio (PK)
    private String animeDetailUrl;   // URL base del anime
    private int episodeNumber;
    private long watchedAt;
    
    // --- CAMPOS NUEVOS para sincronización en Firestore ---
    private String userId;           // UID del usuario (para sync multi-dispositivo)
    private String animeTitle;       // Título del anime
    private String imageUrl;         // URL de la imagen/thumbnail
    private long progressMs;         // Milisegundos exactos de progreso
    private long durationMs;         // Duración total del episodio
    private boolean completed;       // Si el episodio se vio completo
    
    // --- CAMPOS de estado de sincronización ---
    private boolean isSynced;        // true if ya se sincronizó con Firestore
    private long lastSyncTimestamp;  // Última vez que se sincronizó
    
    // --- CAMPOS para cola de reintentos ---
    private int retryCount;          // Número de reintentos intentados
    private long lastRetryTimestamp; // Último reintento
    private String lastError;        // Último mensaje de error

    // --- CAMPOS para resolución de conflictos ---
    private long updatedAt;
    private int version;
    private int progressPercent;

    public WatchedEpisodeEntity() {
        this.watchedAt = System.currentTimeMillis();
        this.isSynced = false;
        this.completed = false;
        this.retryCount = 0;
        this.progressMs = 0L;
        this.durationMs = 0L;
        this.updatedAt = System.currentTimeMillis();
        this.version = 1;
        this.progressPercent = 0;
    }

    @Ignore
    public WatchedEpisodeEntity(String episodeUrl, String animeDetailUrl,
                                 int episodeNumber) {
        this();
        this.episodeUrl = episodeUrl;
        this.animeDetailUrl = animeDetailUrl;
        this.episodeNumber = episodeNumber;
    }

    // Constructor completo para sincronización
    @Ignore
    public WatchedEpisodeEntity(@NonNull String episodeUrl, String animeDetailUrl,
                                 int episodeNumber, String userId, String animeTitle,
                                 String imageUrl, long progressMs, long durationMs,
                                 boolean completed) {
        this(episodeUrl, animeDetailUrl, episodeNumber);
        this.userId = userId;
        this.animeTitle = animeTitle;
        this.imageUrl = imageUrl;
        this.progressMs = progressMs;
        this.durationMs = durationMs;
        this.completed = completed;
    }

    // ============================================================
    // Getters y Setters
    // ============================================================

    @NonNull
    public String getEpisodeUrl() { return episodeUrl; }
    public void setEpisodeUrl(@NonNull String episodeUrl) { this.episodeUrl = episodeUrl; }

    public String getAnimeDetailUrl() { return animeDetailUrl; }
    public void setAnimeDetailUrl(String animeDetailUrl) { this.animeDetailUrl = animeDetailUrl; }

    public int getEpisodeNumber() { return episodeNumber; }
    public void setEpisodeNumber(int episodeNumber) { this.episodeNumber = episodeNumber; }

    public long getWatchedAt() { return watchedAt; }
    public void setWatchedAt(long watchedAt) { this.watchedAt = watchedAt; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getAnimeTitle() { return animeTitle; }
    public void setAnimeTitle(String animeTitle) { this.animeTitle = animeTitle; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public long getProgressMs() { return progressMs; }
    public void setProgressMs(long progressMs) { this.progressMs = progressMs; }

    public long getDurationMs() { return durationMs; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }

    public boolean isCompleted() { return completed; }
    public void setCompleted(boolean completed) { this.completed = completed; }

    public boolean isSynced() { return isSynced; }
    public void setSynced(boolean synced) { isSynced = synced; }

    public long getLastSyncTimestamp() { return lastSyncTimestamp; }
    public void setLastSyncTimestamp(long lastSyncTimestamp) { this.lastSyncTimestamp = lastSyncTimestamp; }

    public int getRetryCount() { return retryCount; }
    public void setRetryCount(int retryCount) { this.retryCount = retryCount; }

    public long getLastRetryTimestamp() { return lastRetryTimestamp; }
    public void setLastRetryTimestamp(long lastRetryTimestamp) { this.lastRetryTimestamp = lastRetryTimestamp; }

    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }

    public int getProgressPercent() { return progressPercent; }
    public void setProgressPercent(int progressPercent) { this.progressPercent = progressPercent; }

    // ============================================================
    // Métodos útiles
    // ============================================================

    /** Marca como sincronizado exitosamente */
    public void markSynced() {
        this.isSynced = true;
        this.lastSyncTimestamp = System.currentTimeMillis();
        this.retryCount = 0;
        this.lastError = null;
    }

    /** Incrementa contador de reintentos */
    public void incrementRetry() {
        this.retryCount++;
        this.lastRetryTimestamp = System.currentTimeMillis();
    }

    /** Determina si debe reintentarse (máx 3 intentos) */
    public boolean shouldRetry() {
        return retryCount < 3;
    }

    @NonNull
    @Override
    public String toString() {
        return "WatchedEpisodeEntity{" +
                "episodeUrl='" + episodeUrl + '\'' +
                ", animeDetailUrl='" + animeDetailUrl + '\'' +
                ", episodeNumber=" + episodeNumber +
                ", userId='" + userId + '\'' +
                ", isSynced=" + isSynced +
                ", completed=" + completed +
                '}';
    }
}