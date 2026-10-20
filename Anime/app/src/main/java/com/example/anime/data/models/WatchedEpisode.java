package com.example.anime.data.models;

import com.example.anime.data.local.entity.WatchedEpisodeEntity;

public class WatchedEpisode {

    public static final String SUBCOLLECTION = "watchedEpisodes";

    private String episodeUrl;
    private String playbackGeneration;
    public String getPlaybackGeneration() { return playbackGeneration; }
    public void setPlaybackGeneration(String value) { playbackGeneration = value; }
    private String animeDetailUrl;
    private int episodeNumber;
    private String animeTitle;
    private String imageUrl;
    private long watchedAt;
    private long progressMs;
    private long durationMs;
    private boolean completed;
    private String userId;
    private long updatedAt;
    private int version;
    private int progressPercent;

    public WatchedEpisode() {
        this.watchedAt = System.currentTimeMillis();
        this.completed = false;
        this.updatedAt = System.currentTimeMillis();
        this.version = 1;
        this.progressPercent = 0;
    }

    public WatchedEpisode(String episodeUrl, String animeDetailUrl,
                           int episodeNumber, String userId) {
        this();
        this.episodeUrl = episodeUrl;
        this.animeDetailUrl = animeDetailUrl;
        this.episodeNumber = episodeNumber;
        this.userId = userId;
    }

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

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }

    public int getProgressPercent() { return progressPercent; }
    public void setProgressPercent(int progressPercent) { this.progressPercent = progressPercent; }

    public WatchedEpisodeEntity toEntity() {
        WatchedEpisodeEntity entity = new WatchedEpisodeEntity(
                episodeUrl, animeDetailUrl, episodeNumber, userId,
                animeTitle, imageUrl, progressMs, durationMs, completed);
        entity.setWatchedAt(watchedAt);
        entity.setUpdatedAt(updatedAt);
        entity.setVersion(version);
        entity.setProgressPercent(progressPercent);
        entity.setSynced(true);
        return entity;
    }
}
