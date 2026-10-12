package com.example.anime.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.example.anime.data.local.entity.ContinueWatchingEntity;

import java.util.List;

@Dao
public interface ContinueWatchingDao {

    @Query("SELECT * FROM continue_watching ORDER BY lastWatchedAt DESC")
    List<ContinueWatchingEntity> getAll();

    @Query("SELECT * FROM continue_watching ORDER BY lastWatchedAt DESC")
    LiveData<List<ContinueWatchingEntity>> getAllLive();

    @Query("SELECT * FROM continue_watching WHERE animeId = :animeId LIMIT 1")
    ContinueWatchingEntity getById(String animeId);

    @Query("SELECT * FROM continue_watching WHERE hasNewEpisode = 1 ORDER BY lastWatchedAt DESC")
    List<ContinueWatchingEntity> getWithNewEpisodes();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(ContinueWatchingEntity entity);

    @Update
    void update(ContinueWatchingEntity entity);

    @Delete
    void delete(ContinueWatchingEntity entity);

    @Query("DELETE FROM continue_watching WHERE animeId = :animeId")
    void deleteById(String animeId);

    @Query("DELETE FROM continue_watching")
    void deleteAll();

    @Query("SELECT COUNT(*) FROM continue_watching")
    int count();

    @Query("UPDATE continue_watching SET broadcastDay = :day WHERE animeId = :animeId")
    void updateBroadcastDay(String animeId, String day);

    @Query("UPDATE continue_watching SET lastWeeklyEpisodeDetectedAt = :timestamp WHERE animeId = :animeId")
    void updateLastWeeklyEpisodeDetectedAt(String animeId, long timestamp);
}