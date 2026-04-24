package com.example.anime.database.entities;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

/**
 * Room entity for caching anime schedule/calendar
 * TTL: 3 days (schedule changes weekly)
 */
@Entity(tableName = "cached_schedules")
public class CachedSchedule {
    
    @PrimaryKey
    @NonNull
    public String scheduleKey; // "schedule_jkanime", "schedule_latinoyt", etc.
    
    public String jsonScheduleData; // Serialized list of AnimeSchedule objects
    public long cachedAt;
    public String source; // "jkanime", "latinoyt", etc.
    
    private static final long CACHE_TTL_MS = 3 * 24 * 60 * 60 * 1000L; // 3 days
    
    public CachedSchedule() {
    }
    
    @Ignore
    
    public CachedSchedule(String scheduleKey, String jsonScheduleData, String source) {
        this.scheduleKey = scheduleKey;
        this.jsonScheduleData = jsonScheduleData;
        this.source = source;
        this.cachedAt = System.currentTimeMillis();
    }
    
    public boolean isExpired() {
        return System.currentTimeMillis() - cachedAt > CACHE_TTL_MS;
    }
    
    public boolean isValid() {
        return !isExpired() && jsonScheduleData != null && !jsonScheduleData.isEmpty();
    }
}
