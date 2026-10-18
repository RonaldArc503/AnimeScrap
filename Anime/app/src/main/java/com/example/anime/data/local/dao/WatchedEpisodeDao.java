package com.example.anime.data.local.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.anime.data.local.entity.WatchedEpisodeEntity;

import java.util.List;

@Dao
public interface WatchedEpisodeDao {

    @Query("SELECT * FROM watched_episodes ORDER BY watchedAt DESC")
    List<WatchedEpisodeEntity> getAll();

    @Query("SELECT * FROM watched_episodes ORDER BY watchedAt DESC")
    androidx.lifecycle.LiveData<List<WatchedEpisodeEntity>> getAllLive();

    @Query("SELECT * FROM watched_episodes WHERE episodeUrl = :episodeUrl LIMIT 1")
    WatchedEpisodeEntity getByUrl(String episodeUrl);

    @Query("SELECT COUNT(*) > 0 FROM watched_episodes WHERE episodeUrl = :episodeUrl")
    boolean isWatched(String episodeUrl);

    @Query("SELECT * FROM watched_episodes WHERE animeDetailUrl = :animeDetailUrl ORDER BY episodeNumber ASC")
    List<WatchedEpisodeEntity> getByAnime(String animeDetailUrl);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(WatchedEpisodeEntity entity);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<WatchedEpisodeEntity> entities);

    @Delete
    void delete(WatchedEpisodeEntity entity);

    @Query("DELETE FROM watched_episodes WHERE episodeUrl = :episodeUrl")
    void deleteByUrl(String episodeUrl);

    @Query("DELETE FROM watched_episodes")
    void deleteAll();

    @Query("SELECT COUNT(*) FROM watched_episodes")
    int count();

    // ============================================================
    // Nuevos queries para sincronización
    // ============================================================

    @Query("SELECT * FROM watched_episodes WHERE isSynced = 0 ORDER BY watchedAt ASC")
    List<WatchedEpisodeEntity> getUnsynced();

    @Query("SELECT * FROM watched_episodes WHERE userId = :userId ORDER BY watchedAt DESC")
    List<WatchedEpisodeEntity> getByUser(String userId);

    @Query("SELECT * FROM watched_episodes WHERE animeDetailUrl = :animeDetailUrl AND episodeNumber = :episodeNumber LIMIT 1")
    WatchedEpisodeEntity getByAnimeAndEpisode(String animeDetailUrl, int episodeNumber);

    @Query("UPDATE watched_episodes SET isSynced = 1, lastSyncTimestamp = :timestamp WHERE episodeUrl = :episodeUrl")
    void markSynced(String episodeUrl, long timestamp);

    @Query("UPDATE watched_episodes SET isSynced = 1, lastSyncTimestamp = :timestamp WHERE isSynced = 0")
    void markAllSynced(long timestamp);

    @Query("UPDATE watched_episodes SET retryCount = retryCount + 1, lastRetryTimestamp = :timestamp, lastError = :error WHERE episodeUrl = :episodeUrl")
    void markRetry(String episodeUrl, long timestamp, String error);

    @Query("SELECT * FROM watched_episodes WHERE retryCount < 3 AND isSynced = 0 ORDER BY lastRetryTimestamp ASC")
    List<WatchedEpisodeEntity> getPendingRetry();

    @Query("SELECT COUNT(*) FROM watched_episodes WHERE isSynced = 0")
    int countUnsynced();
}