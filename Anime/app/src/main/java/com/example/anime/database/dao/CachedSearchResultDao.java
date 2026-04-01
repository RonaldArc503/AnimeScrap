package com.example.anime.database.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.example.anime.database.entities.CachedSearchResult;
import java.util.List;

@Dao
public interface CachedSearchResultDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(CachedSearchResult result);
    
    @Query("SELECT * FROM cached_search_results WHERE query = :query AND source = :source LIMIT 1")
    CachedSearchResult findByQueryAndSource(String query, String source);
    
    @Query("SELECT * FROM cached_search_results WHERE query = :query")
    List<CachedSearchResult> findByQuery(String query);
    
    @Query("SELECT * FROM cached_search_results")
    List<CachedSearchResult> getAll();
    
    @Query("DELETE FROM cached_search_results WHERE query = :query AND source = :source")
    void deleteByQueryAndSource(String query, String source);
    
    @Delete
    void delete(CachedSearchResult result);
    
    @Query("DELETE FROM cached_search_results")
    void deleteAll();
    
    @Query("DELETE FROM cached_search_results WHERE (strftime('%s', 'now') * 1000 - cachedAt) > (7 * 24 * 60 * 60 * 1000)")
    void deleteExpired();
    
    @Query("SELECT COUNT(*) FROM cached_search_results")
    int getCount();
}
