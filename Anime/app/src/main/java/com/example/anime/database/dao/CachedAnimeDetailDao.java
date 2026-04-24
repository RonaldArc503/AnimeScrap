package com.example.anime.database.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.example.anime.database.entities.CachedAnimeDetail;
import java.util.List;

@Dao
public interface CachedAnimeDetailDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(CachedAnimeDetail detail);
    
    @Query("SELECT * FROM cached_anime_details WHERE detailUrl = :url LIMIT 1")
    CachedAnimeDetail findByUrl(String url);
    
    @Query("SELECT * FROM cached_anime_details")
    List<CachedAnimeDetail> getAll();
    
    @Query("DELETE FROM cached_anime_details WHERE detailUrl = :url")
    void deleteByUrl(String url);
    
    @Delete
    void delete(CachedAnimeDetail detail);
    
    @Query("DELETE FROM cached_anime_details")
    void deleteAll();
    
    @Query("DELETE FROM cached_anime_details WHERE (strftime('%s', 'now') * 1000 - cachedAt) > (24 * 60 * 60 * 1000)")
    void deleteExpired();
    
    @Query("SELECT COUNT(*) FROM cached_anime_details")
    int getCount();
}
