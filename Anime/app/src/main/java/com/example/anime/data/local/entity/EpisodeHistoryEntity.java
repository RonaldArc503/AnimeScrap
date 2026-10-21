package com.example.anime.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** One history card per episode. Image and playback clocks are independent. */
@Entity(tableName = "episode_history", indices = {@Index("animeId")})
public class EpisodeHistoryEntity {
    @PrimaryKey @NonNull public String episodeUrl = "";
    public String animeId = "";
    public String animeTitle = "";
    public String episodeLabel = "";
    public String thumbnailUrl = "";
    public String posterUrl = "";
    public String source = "";
    public long progressMs;
    public boolean watched;
    public boolean visible = true;
    public long lastViewedAt;
    public long updatedAt;
    public long imageUpdatedAt;
    public long thumbnailUpdatedAt;
    public long posterUpdatedAt;
    public long positionUpdatedAt;
    public long watchedUpdatedAt;
    public long visibilityUpdatedAt;

    public EpisodeHistoryEntity() {}
}
