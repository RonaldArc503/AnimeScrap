package com.example.anime.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "watch_tracking")
public class WatchTrackingEntity {
    @PrimaryKey @NonNull public String animeId = "";
    public String title = "";
    public String poster = "";
    public String detailUrl = "";
    public String source = "";
    public String stateJson = "";
    public long updatedAt;
}
