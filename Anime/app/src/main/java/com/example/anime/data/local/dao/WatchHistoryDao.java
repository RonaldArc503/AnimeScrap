package com.example.anime.data.local.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.example.anime.data.local.entity.WatchHistoryEntity;

import java.util.List;

@Dao
public interface WatchHistoryDao {
    @Query("SELECT * FROM watch_history ORDER BY watchedAt DESC")
    androidx.lifecycle.LiveData<List<WatchHistoryEntity>> getAllLive();


    @Query("SELECT * FROM watch_history ORDER BY watchedAt DESC")
    List<WatchHistoryEntity> getAll();

    @Query("SELECT * FROM watch_history WHERE animeId = :animeId LIMIT 1")
    WatchHistoryEntity getById(String animeId);

    @Query("SELECT * FROM watch_history WHERE completed = 0 ORDER BY watchedAt DESC")
    List<WatchHistoryEntity> getInProgress();

    @Query("SELECT * FROM watch_history WHERE completed = 1 ORDER BY completedAt DESC")
    List<WatchHistoryEntity> getCompleted();

    @Query("SELECT * FROM watch_history WHERE animeId = :animeId LIMIT 1")
    WatchHistoryEntity getProgress(String animeId);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(WatchHistoryEntity entity);

    @Update
    void update(WatchHistoryEntity entity);

    @Delete
    void delete(WatchHistoryEntity entity);

    @Query("DELETE FROM watch_history WHERE animeId = :animeId")
    void deleteById(String animeId);

    @Query("DELETE FROM watch_history")
    void deleteAll();
}