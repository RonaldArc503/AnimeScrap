package com.example.anime.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.anime.data.local.entity.EpisodeHistoryEntity;
import java.util.List;

@Dao
public interface EpisodeHistoryDao {
    @Query("SELECT * FROM episode_history ORDER BY lastViewedAt DESC")
    List<EpisodeHistoryEntity> getAll();

    @Query("SELECT * FROM episode_history ORDER BY lastViewedAt DESC")
    LiveData<List<EpisodeHistoryEntity>> getAllLive();

    @Query("SELECT * FROM episode_history WHERE animeId = :animeId ORDER BY lastViewedAt DESC")
    List<EpisodeHistoryEntity> getByAnime(String animeId);

    @Query("SELECT * FROM episode_history WHERE episodeUrl = :episodeUrl LIMIT 1")
    EpisodeHistoryEntity getByUrl(String episodeUrl);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(EpisodeHistoryEntity entity);

    @Query("DELETE FROM episode_history")
    void deleteAll();
}
