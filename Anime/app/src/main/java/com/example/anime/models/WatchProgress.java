package com.example.anime.models;

import com.google.gson.annotations.SerializedName;

/**
 * Modelo para rastrear progreso de reproducción de episodios
 */
public class WatchProgress {
    
    @SerializedName("url")
    public String url;
    
    @SerializedName("anime_title")
    public String animeTitle;
    
    @SerializedName("episode_number")
    public String episodeNumber;
    
    @SerializedName("duration_ms")
    public long durationMs;
    
    @SerializedName("progress_ms")
    public long progressMs;
    
    @SerializedName("last_watched_timestamp")
    public long lastWatchedTime;
    
    @SerializedName("poster_url")
    public String posterUrl;
    
    public WatchProgress() {}
    
    public WatchProgress(String url, String animeTitle, String episodeNumber) {
        this.url = url;
        this.animeTitle = animeTitle;
        this.episodeNumber = episodeNumber;
        this.lastWatchedTime = System.currentTimeMillis();
    }
    
    /**
     * Obtiene el porcentaje de progreso (0-100)
     */
    public int getProgressPercent() {
        if (durationMs == 0) return 0;
        return (int) ((progressMs * 100) / durationMs);
    }
    
    /**
     * Obtiene el texto "X horas atrás", "hace 2 días", etc.
     */
    public String getTimeAgoText() {
        long now = System.currentTimeMillis();
        long diff = now - lastWatchedTime;
        
        // Segundos
        long seconds = diff / 1000;
        if (seconds < 60) {
            return "hace " + seconds + "s";
        }
        
        // Minutos
        long minutes = seconds / 60;
        if (minutes < 60) {
            return "hace " + minutes + "m";
        }
        
        // Horas
        long hours = minutes / 60;
        if (hours < 24) {
            return "hace " + hours + "h";
        }
        
        // Días
        long days = hours / 24;
        if (days == 1) {
            return "ayer";
        }
        if (days < 7) {
            return "hace " + days + " días";
        }
        
        // Semanas
        long weeks = days / 7;
        if (weeks < 4) {
            return "hace " + weeks + " semanas";
        }
        
        return "hace mucho tiempo";
    }
    
    /**
     * Verifica si está casi terminado (> 90%)
     */
    public boolean isAlmostFinished() {
        return getProgressPercent() >= 90;
    }
    
    /**
     * Verifica si es muy reciente (< 1 hora)
     */
    public boolean isRecent() {
        long diff = System.currentTimeMillis() - lastWatchedTime;
        return diff < 60 * 60 * 1000;  // Menos de 1 hora
    }
}
