package com.example.anime.database.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.example.anime.database.entities.CachedEpisodeList;
import java.util.List;

@Dao
public interface CachedEpisodeListDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(CachedEpisodeList episodeList);
    
    @Query("SELECT * FROM cached_episode_lists WHERE animeDetailUrl = :url LIMIT 1")
    CachedEpisodeList findByAnimeUrl(String url);
    
    @Query("SELECT * FROM cached_episode_lists")
    List<CachedEpisodeList> getAll();
    
    @Query("DELETE FROM cached_episode_lists WHERE animeDetailUrl = :url")
    void deleteByAnimeUrl(String url);
    
    @Delete
    void delete(CachedEpisodeList episodeList);
    
    @Query("DELETE FROM cached_episode_lists")
    void deleteAll();
    
    @Query("DELETE FROM cached_episode_lists WHERE (strftime('%s', 'now') * 1000 - cachedAt) > (12 * 60 * 60 * 1000)")
    void deleteExpired();
    
    @Query("SELECT COUNT(*) FROM cached_episode_lists")
    int getCount();
}
